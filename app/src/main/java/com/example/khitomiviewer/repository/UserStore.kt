package com.example.khitomiviewer.repository

import com.example.khitomiviewer.json.GalleryBrief
import com.example.khitomiviewer.json.GalleryRecordBrief
import com.example.khitomiviewer.json.TagBrief
import com.example.khitomiviewer.json.TagsAndGalleries
import com.example.khitomiviewer.room.KHitomiDatabase
import com.example.khitomiviewer.room.GalleryFullDto
import com.example.khitomiviewer.room.MigrationMarker
import com.example.khitomiviewer.room.UserDatabase
import kotlinx.coroutines.flow.onStart
import java.util.concurrent.Callable

// Called on IO. Serialize changes and the transitional catalog mirror in the same order.
class UserStore(private val db: UserDatabase, private val catalog: KHitomiDatabase) {
    private val dao = db.users()
    private val galleries = catalog.galleryDao()
    private val tags = catalog.tagDao()
    private var initialized = false

    val galleryStates = dao.observeGalleries().onStart { prepare() }
    val tagStates = dao.observeTags().onStart { prepare() }

    @Synchronized
    fun prepare() {
        if (initialized) return
        if (!dao.migrated()) {
            val original = catalogSnapshot()
            db.runInTransaction {
                if (!dao.migrated()) {
                    save(original)
                    check(snapshot() == original) { "사용자 데이터 이전 검증 실패" }
                    dao.markMigrated(MigrationMarker())
                }
            }
        }
        initialized = true
    }

    private fun catalogSnapshot() = catalog.runInTransaction(Callable {
        TagsAndGalleries(
            galleries.preferences().sortedBy { it.gId },
            tags.findLikeOrDislike().sortedByDescending { it.likeStatusChangedAt }
                .distinctBy { it.name }.map { TagBrief(it.name, it.likeStatus, it.likeStatusChangedAt) }
                .sortedBy { it.name },
            galleries.history().sortedBy { it.gId }
        )
    })

    private fun snapshot() = TagsAndGalleries(dao.galleries(), dao.tags().sortedBy { it.name }, dao.history())

    @Synchronized
    fun export(): TagsAndGalleries {
        prepare()
        return db.runInTransaction(Callable { snapshot() })
    }

    // A missing history array in older JSON must leave existing records intact.
    @Synchronized
    fun merge(data: TagsAndGalleries) {
        val checked = data.validated()
        prepare()
        db.runInTransaction { save(checked) }
        mirror(checked)
    }

    private fun save(data: TagsAndGalleries) {
        if (data.galleries.isNotEmpty()) {
            dao.putGalleries(data.galleries)
            if (data.galleries.any { it.likeStatus == 1 }) dao.removeNeutralGalleries()
        }
        if (data.tags.isNotEmpty()) {
            dao.putTags(data.tags)
            if (data.tags.any { it.likeStatus == 1 }) dao.removeNeutralTags()
        }
        data.galleryRecords?.let { dao.putHistory(it) }
    }

    fun setGallery(id: Long, status: Int, time: Long) =
        merge(TagsAndGalleries(listOf(GalleryBrief(id, status, time)), emptyList()))

    fun setTag(name: String, status: Int, time: Long) =
        merge(TagsAndGalleries(emptyList(), listOf(TagBrief(name, status, time))))

    @Synchronized
    fun withUserState(row: GalleryFullDto): GalleryFullDto {
        prepare()
        val record = dao.record(row.gId)
        return row.copy(
            likeStatus = dao.gallery(row.gId)?.likeStatus ?: 1,
            lastReadAt = record?.lastReadAt ?: 0,
            lastReadPage = record?.lastReadPage ?: 0,
            tags = row.tags.map { tag ->
                val state = dao.tag(tag.name)
                tag.copy(likeStatus = state?.likeStatus ?: 1, likeStatusChangedAt = state?.likeStatusChangedAt ?: 0)
            }
        )
    }

    fun lastPage(id: Long): Int {
        prepare()
        return dao.record(id)?.lastReadPage ?: 0
    }

    @Synchronized
    fun read(id: Long, page: Int? = null) {
        prepare()
        val old = dao.record(id)
        val record = GalleryRecordBrief(
            id, if (page == null || old == null) System.currentTimeMillis() else old.lastReadAt,
            page ?: old?.lastReadPage ?: 0
        )
        dao.putHistory(listOf(record))
        galleries.updateRecord(id, record.lastReadAt, record.lastReadPage)
    }

    @Synchronized
    fun clearRecord(id: Long) {
        prepare()
        dao.clearHistory(id)
        galleries.updateRecord(id, 0, 0)
    }

    // Re-apply user state if a previously missing item arrives during a crawl.
    @Synchronized
    fun onGalleryAdded(id: Long) {
        prepare()
        dao.gallery(id)?.let { galleries.updateGalleryLike(id, it.likeStatus, it.likeStatusChangedAt) }
        dao.record(id)?.let { galleries.updateRecord(id, it.lastReadAt, it.lastReadPage) }
    }

    @Synchronized
    fun onTagAdded(name: String) {
        prepare()
        dao.tag(name)?.let { tags.updateTagLikeByName(name, it.likeStatus, it.likeStatusChangedAt) }
    }

    // Repair an interrupted mirror on startup. Never copy catalog changes back over user data.
    @Synchronized
    fun reconcile() {
        val source = export()
        val old = catalogSnapshot()
        val existing = old.galleries.associateBy { it.gId }
        val existingTags = old.tags.associateBy { it.name }
        val history = old.galleryRecords.orEmpty().associateBy { it.gId }
        val changes = source.galleries.filter { existing[it.gId] != it } +
            (existing.keys - source.galleries.map { it.gId }.toSet()).map { GalleryBrief(it, 1) }
        val tagChanges = source.tags.filter { existingTags[it.name] != it } +
            (existingTags.keys - source.tags.map { it.name }.toSet()).map { TagBrief(it, 1) }
        val records = source.galleryRecords.orEmpty()
        val recordChanges = records.filter { history[it.gId] != it } +
            (history.keys - records.map { it.gId }.toSet()).map { GalleryRecordBrief(it, 0, 0) }
        mirror(TagsAndGalleries(changes, tagChanges, recordChanges))
    }

    private fun mirror(data: TagsAndGalleries) {
        catalog.runInTransaction {
            data.galleries.forEach { galleries.updateGalleryLike(it.gId, it.likeStatus, it.likeStatusChangedAt) }
            data.galleryRecords?.forEach { galleries.updateRecord(it.gId, it.lastReadAt, it.lastReadPage) }
            val byName = data.tags.associateBy { it.name }
            byName.keys.chunked(500).forEach { names ->
                for (local in tags.byNames(names)) {
                    val tag = byName.getValue(local.name)
                    tags.updateTagLike(local.tagId, tag.likeStatus, tag.likeStatusChangedAt)
                }
            }
        }
    }
}

internal fun TagsAndGalleries.validated(): TagsAndGalleries {
    require(galleries.all { it.gId > 0 && it.likeStatus in 0..2 }) { "갤러리 정보가 올바르지 않습니다." }
    require(tags.all { it.name.isNotBlank() && it.likeStatus in 0..2 }) { "태그 정보가 올바르지 않습니다." }
    require(galleryRecords.orEmpty().all { it.gId > 0 && it.lastReadPage >= 0 }) { "열람 기록이 올바르지 않습니다." }
    return copy(tags = tags.map { it.copy(name = it.name.trim()) })
}
