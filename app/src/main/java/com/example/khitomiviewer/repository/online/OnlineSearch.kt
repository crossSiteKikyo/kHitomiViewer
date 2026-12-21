package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class OnlineSearch(val tags: List<Tag> = emptyList(), val title: String = "", val gid: Int? = null) {
    val names = tags.map { it.name }.toSet()
    internal val indexedNames = names - missingFields
    val active get() = names.isNotEmpty() || title.isNotBlank() || gid != null
}

// These labels describe absent metadata. They have no corresponding CDN index.
internal val missingFields = setOf("artist:null", "group:null", "parody:null")

internal suspend fun OnlineRepository.searchIds(
    search: OnlineSearch, refresh: Boolean
): IntArray = withContext(Dispatchers.Default) {
    // fetchRows still checks tags and title for direct IDs.
    search.gid?.let { return@withContext intArrayOf(it) }
    val keys = search.indexedNames
    if (keys.isEmpty()) return@withContext koreanIds(refresh)
    if (keys.size == 1) return@withContext tagIds(keys.first(), refresh).distinct().toIntArray()

    // awaitAll keeps selection order even if a later tag finishes first.
    val indexes = coroutineScope {
        keys.map { name -> async { tagIds(name, refresh) } }.awaitAll()
    }
    val ordered = indexes.first()
    val bySize = indexes.sortedBy { it.size }
    val common = bySize.first().toMutableSet()
    for (index in bySize.drop(1)) {
        if (common.isEmpty()) break
        if (index === ordered) continue
        val matches = HashSet<Int>()
        for (id in index) if (id in common) matches.add(id)
        common.retainAll(matches)
    }
    // Emit each match once in the first selected tag's server order.
    val result = IntArray(common.size)
    var count = 0
    for (id in ordered) {
        if (common.isEmpty()) break
        if (common.remove(id)) result[count++] = id
    }
    if (count == result.size) result else result.copyOf(count)
}
