package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class OnlineSearch(val tags: List<Tag> = emptyList(), val keywords: String = "", val gid: Int? = null) {
    val names = tags.map { it.name }.toSet()
    internal val indexedNames = names - missingFields
    internal val terms = keywordTerms(keywords)
    internal val key get() = SearchKey(names, terms.toSet(), gid)
    internal val hasIndexFilter = gid != null || indexedNames.isNotEmpty() || terms.isNotEmpty()
    val active get() = names.isNotEmpty() || terms.isNotEmpty() || gid != null
}

internal data class SearchKey(val tags: Set<String>, val terms: Set<String>, val gid: Int?)

internal fun keywordTerms(keywords: String) = keywords.trim().lowercase().split(Regex("\\s+"))
    .map { it.replace('_', ' ') }.filter { it.isNotBlank() }.distinct()

// These labels describe absent metadata. They have no corresponding CDN index.
internal val missingFields = setOf("artist:null", "group:null", "parody:null")

internal suspend fun OnlineRepository.searchIds(
    search: OnlineSearch, refresh: Boolean
): IntArray = withContext(Dispatchers.Default) {
    if (search.terms.isEmpty()) return@withContext baseIds(search, refresh)
    val base = async { baseIds(search, refresh) }
    val hits = keywordIndexes(search.terms, refresh)
    intersectOrdered(listOf(base.await()) + hits)
}

private suspend fun OnlineRepository.baseIds(search: OnlineSearch, refresh: Boolean): IntArray {
    // Direct ID lookups still check selected tags in fetchRows.
    search.gid?.let { return intArrayOf(it) }
    val keys = search.indexedNames
    if (keys.isEmpty()) return koreanIds(refresh)
    if (keys.size == 1) return tagIds(keys.first(), refresh).distinct().toIntArray()

    // awaitAll keeps selection order even if a later tag finishes first.
    val indexes = coroutineScope {
        keys.map { name -> async { tagIds(name, refresh) } }.awaitAll()
    }
    return intersectOrdered(indexes)
}

private fun intersectOrdered(indexes: List<IntArray>): IntArray {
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
    // Emit each match once in the Korean or first selected tag's server order.
    val result = IntArray(common.size)
    var count = 0
    for (id in ordered) {
        if (common.isEmpty()) break
        if (common.remove(id)) result[count++] = id
    }
    return if (count == result.size) result else result.copyOf(count)
}
