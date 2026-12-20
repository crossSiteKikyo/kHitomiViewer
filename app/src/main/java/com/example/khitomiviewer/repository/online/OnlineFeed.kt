package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.PreferenceManager
import com.example.khitomiviewer.json.GalleryInfo
import com.example.khitomiviewer.room.GalleryFullDto
import com.example.khitomiviewer.room.KHitomiDatabase
import com.example.khitomiviewer.room.GalleryState
import com.example.khitomiviewer.repository.UserStore
import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

internal data class FeedPreferences(
    val galleries: Map<Long, GalleryState>,
    val tags: Map<String, Tag>,
    val types: Map<String, Long>,
    val allTypes: Map<String, Long> = types,
    val subscription: Boolean = false
) {
    val liked = tags.filterValues { it.likeStatus == 2 }.keys

    fun forMode(mode: FeedMode) = if (mode == FeedMode.SUBSCRIPTIONS)
        copy(types = allTypes, subscription = true) else this

    fun acceptsGallery(id: Long) = subscription || galleries[id]?.likeStatus != 0

    fun acceptsTags(names: List<String>) = if (subscription) names.any { it in liked }
        else names.none { tags[it]?.likeStatus == 0 }

    fun applyTo(row: GalleryFullDto): GalleryFullDto? {
        val state = galleries[row.gId]
        if (!acceptsGallery(row.gId) || row.typeName !in types || !acceptsTags(row.tags.map { it.name })) return null
        val updated = row.tags.map { tag ->
            val pref = tags[tag.name]
            tag.copy(likeStatus = pref?.likeStatus ?: 1, likeStatusChangedAt = pref?.likeStatusChangedAt ?: 0L)
        }
        return row.copy(
            tags = updated, likeStatus = state?.likeStatus ?: 1,
            lastReadAt = state?.lastReadAt ?: 0, lastReadPage = state?.lastReadPage ?: 0
        )
    }
}

internal fun GalleryInfo.tagNames(): List<String> = buildList {
    if (artists.isNullOrEmpty()) add("artist:null") else artists.forEach { add(it.toArtistString()) }
    if (groups.isNullOrEmpty()) add("group:null") else groups.forEach { add(it.toGroupString()) }
    if (parodys.isNullOrEmpty()) add("parody:null") else parodys.forEach { add(it.toParodyString()) }
    characters?.forEach { add(it.toCharacterString()) }
    tags?.forEach { add(it.toTagString()) }
}.distinct()

/** Room supplies local preferences, tag labels and IDs for the existing dialogs only. */
class OnlineFeed internal constructor(
    private val online: OnlineRepository,
    private val db: KHitomiDatabase,
    prefs: PreferenceManager,
    users: UserStore
) {
    internal val preferences = combine(
        users.galleryStates.distinctUntilChanged(),
        users.tagStates.distinctUntilChanged(),
        prefs.typeIdList.distinctUntilChanged()
    ) { galleries, tags, enabled ->
        val types = db.typeDao().findAll().associate { it.name to it.typeId }
        FeedPreferences(
            galleries.associateBy { it.gId },
            tags.associate { it.name to Tag(name = it.name, likeStatus = it.likeStatus, likeStatusChangedAt = it.likeStatusChangedAt) },
            types.filterValues { it in enabled }, types
        )
    }.flowOn(Dispatchers.IO)

    internal suspend fun index(
        mode: FeedMode, period: RankPeriod, search: OnlineSearch, prefs: FeedPreferences, refresh: Boolean
    ) = online.feedIndex(mode, period, search, prefs.liked, refresh)

    internal suspend fun suggestions(keyword: String, selected: List<Tag>) = withContext(Dispatchers.IO) {
        db.tagDao().findByKeyword("%$keyword%", selected.map { it.tagId }, 15)
    }

    internal suspend fun batch(
        ids: IntArray, preferences: FeedPreferences, refresh: Boolean, search: OnlineSearch
    ): List<GalleryFullDto> = withContext(Dispatchers.IO) {
        val rows = fetchRows(online, ids, preferences, refresh, search)
        val names = rows.flatMap { row -> row.tags.map { it.name } }.distinct()
        val local = names.chunked(500).flatMap { db.tagDao().byNames(it) }.associateBy { it.name }
        rows.map { row ->
            row.copy(tags = row.tags.map { local[it.name] ?: it })
        }
    }
}

// Commit a complete batch only. A transient failure leaves its cursor unchanged for retry.
internal suspend fun fetchRows(
    online: OnlineRepository, ids: IntArray, preferences: FeedPreferences, refresh: Boolean,
    search: OnlineSearch = OnlineSearch()
): List<GalleryFullDto> = coroutineScope {
    ids.filter { preferences.acceptsGallery(it.toLong()) }.map { id ->
        async {
            try {
                val info = online.info(id, refresh)
                val type = preferences.types[info.type] ?: return@async null
                if (!info.title.contains(search.title, ignoreCase = true)) return@async null
                val names = info.tagNames()
                if (!names.containsAll(search.names)) return@async null
                if (!preferences.acceptsTags(names)) return@async null
                val full = online.withThumbnails(info, refresh)
                val user = preferences.galleries[id.toLong()]
                GalleryFullDto(
                    gId = id.toLong(), title = info.title, thumb1 = full.thumb1, thumb2 = full.thumb2,
                    date = info.date, filecount = info.files.size, likeStatus = user?.likeStatus ?: 1,
                    typeId = type, typeName = info.type, lastReadAt = user?.lastReadAt ?: 0,
                    lastReadPage = user?.lastReadPage ?: 0,
                    tags = names.map { preferences.tags[it] ?: Tag(name = it) }
                )
            } catch (e: OnlineHttpException) {
                if (e.status == 404 || e.status == 410) null else throw e
            }
        }
    }.awaitAll().filterNotNull()
}
