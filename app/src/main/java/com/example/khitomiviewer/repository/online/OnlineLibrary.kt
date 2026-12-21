package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.repository.UserStore
import com.example.khitomiviewer.room.GalleryFullDto
import com.example.khitomiviewer.room.GalleryState
import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

enum class Shelf { LIKED, DISLIKED, HISTORY }

data class LibraryPage<T>(val items: List<T>, val page: Long, val pages: Long)

internal fun <T> List<T>.page(number: Long, size: Int): LibraryPage<T> {
    require(size > 0)
    val pages = ((this.size - 1) / size + 1).toLong()
    val page = number.coerceIn(1, pages)
    return LibraryPage(drop(((page - 1) * size).toInt()).take(size), page, pages)
}

internal fun List<GalleryState>.shelf(shelf: Shelf, order: String): List<GalleryState> =
    filter {
        when (shelf) {
            Shelf.LIKED -> it.likeStatus == 2
            Shelf.DISLIKED -> it.likeStatus == 0
            Shelf.HISTORY -> it.lastReadAt > 0 || it.lastReadPage > 0
        }
    }.sortedWith(compareByDescending<GalleryState> {
        when {
            shelf == Shelf.HISTORY -> it.lastReadAt
            order == "gId" -> it.gId
            else -> it.likeStatusChangedAt
        }
    }.thenByDescending { it.gId })

data class LibraryItem(val state: GalleryState, val row: GalleryFullDto? = null, val error: String? = null)

internal fun Exception.lookupMessage(): String {
    if (this is CancellationException) throw this
    return when ((this as? OnlineHttpException)?.status) {
        404, 410 -> "서버에서 찾을 수 없는 갤러리입니다."
        429 -> "요청이 많습니다. 잠시 후 다시 시도하세요."
        else -> "정보를 불러오지 못했습니다. 연결을 확인하세요."
    }
}

internal suspend fun OnlineRepository.libraryItem(
    state: GalleryState, tags: Map<String, Tag>
): LibraryItem {
    val id = state.gId
    if (id !in 1..Int.MAX_VALUE.toLong()) return LibraryItem(state, error = "지원하지 않는 갤러리 번호입니다.")
    return try {
        val info = withTimeoutOrNull(15_000) { info(id.toInt()) }
            ?: return LibraryItem(state, error = "정보 요청 시간이 초과됐습니다.")
        val thumbs = try {
            withTimeoutOrNull(6_000) { withThumbnails(info) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
        val names = info.tagNames()
        val typeId = onlineTypes[info.type] ?: 0L
        LibraryItem(state, GalleryFullDto(
            id, info.title, thumbs?.thumb1.orEmpty(), thumbs?.thumb2.orEmpty(),
            info.date, info.files.size, state.likeStatus, typeId, info.type, state.lastReadAt, state.lastReadPage,
            names.map { tags[it] ?: Tag(name = it) },
            thumb1Ratio = thumbs?.thumb1Ratio ?: DEFAULT_THUMBNAIL_RATIO,
            thumb2Ratio = thumbs?.thumb2Ratio ?: DEFAULT_THUMBNAIL_RATIO
        ))
    } catch (e: Exception) {
        LibraryItem(state, error = e.lookupMessage())
    }
}

class OnlineLibrary internal constructor(
    val online: OnlineRepository,
    private val users: UserStore,
    private val labels: (List<String>) -> List<Tag>
) {
    private val permits = Semaphore(20)

    private fun translated(tags: List<Tag>): List<Tag> {
        val local = tags.map { it.name }.distinct().chunked(500).flatMap(labels).associateBy { it.name }
        return tags.map { tag ->
            local[tag.name]?.let { tag.copy(koreanName = it.koreanName) } ?: tag
        }
    }

    fun tags(status: Int, order: String, page: Long, size: Int) = users.tagStates.map { values ->
        val selected = values.filter { it.likeStatus == status }
        val sorted = if (order == "statusChangedAt") selected.sortedByDescending { it.likeStatusChangedAt }
            else selected.sortedBy { it.name }
        val slice = sorted.page(page, size)
        val tags = slice.items.map { Tag(name = it.name, likeStatus = it.likeStatus, likeStatusChangedAt = it.likeStatusChangedAt) }
        LibraryPage(translated(tags), slice.page, slice.pages)
    }.flowOn(Dispatchers.IO)

    fun galleries(shelf: Shelf, order: String, page: Long, size: Int) = combine(
        users.galleryStates.map { it.shelf(shelf, order).page(page, size) }.distinctUntilChanged(),
        users.tagStates.distinctUntilChanged()
    ) { slice, tags ->
        val states = tags.associate { it.name to Tag(name = it.name, likeStatus = it.likeStatus,
            likeStatusChangedAt = it.likeStatusChangedAt) }
        slice to states
    }.flowOn(Dispatchers.IO)

    suspend fun rows(states: List<GalleryState>, tags: Map<String, Tag>): List<LibraryItem> =
        withContext(Dispatchers.IO) {
            val items = states.map { state ->
                async { permits.withPermit { online.libraryItem(state, tags) } }
            }.awaitAll()
            val names = translated(items.flatMap { it.row?.tags.orEmpty() }.distinctBy { it.name }).associateBy { it.name }
            items.map { item ->
                val row = item.row ?: return@map item
                item.copy(row = row.copy(tags = row.tags.map { names.getValue(it.name) }))
            }
        }

    suspend fun related(ids: List<Long>): List<LibraryItem> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList()
        val korean = online.koreanIds().toHashSet()
        val saved = users.galleryStates.first().associateBy { it.gId }
        val tags = users.tagStates.first().associate { it.name to Tag(name = it.name,
            likeStatus = it.likeStatus, likeStatusChangedAt = it.likeStatusChangedAt) }
        val states = ids.distinct().filter { it in 1..Int.MAX_VALUE.toLong() && it.toInt() in korean }
            .map { saved[it] ?: GalleryState(it, 1, 0, 0) }
        rows(states, tags)
    }

    suspend fun previews(name: String): List<String> = withContext(Dispatchers.IO) {
        val ids = if (name in missingFields) {
            // Absent attributes have no tag index. Limit the number of metadata requests.
            online.koreanIds().take(20).map { id ->
                async { if (name in online.info(id).tagNames()) id else null }
            }.awaitAll().filterNotNull()
        } else online.tagIds(name).distinct().sortedDescending()
        ids.take(3).map { id ->
            async {
                try {
                    online.thumbnails(id).first()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    null
                }
            }
        }.awaitAll().filterNotNull()
    }
}
