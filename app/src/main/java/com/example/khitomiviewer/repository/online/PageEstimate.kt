package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.api.MAX_CDN_REQUESTS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentLinkedQueue

internal val FeedIndex.candidateCount get() = next?.total ?: ids.size

internal class PageEstimate(
    val candidates: Int, private val excluded: IntArray = intArrayOf(),
    val source: IntArray? = null, val incomplete: Boolean = false
) {
    fun excludes(id: Int) = excluded.binarySearch(id) >= 0
}

// Only the unfiltered latest feed has a partial index. Do not fetch it without exclusions.
internal suspend fun OnlineRepository.estimatePages(
    index: FeedIndex, prefs: FeedPreferences, refresh: Boolean
): PageEstimate = withContext(Dispatchers.Default) {
    val initial = PageEstimate(index.candidateCount)
    if (prefs.subscription) return@withContext initial
    val blocked = prefs.tags.filterValues { it.likeStatus == 0 }.keys - missingFields
    if (blocked.isEmpty() && prefs.galleries.values.none { it.likeStatus == 0 }) {
        return@withContext initial
    }
    val ids = if (index.next == null) index.ids else {
        val full = try {
            koreanIds(refresh)
        } catch (_: IOException) {
            return@withContext PageEstimate(index.candidateCount, incomplete = true)
        }
        if (full.size != index.candidateCount || index.ids.indices.any { full[it] != index.ids[it] }) {
            return@withContext PageEstimate(index.candidateCount, incomplete = true)
        }
        full
    }
    var incomplete = false
    val excluded = try {
        if (blocked.isEmpty()) intArrayOf() else blockedUnion(blocked)
    } catch (_: IOException) {
        // A transient failure must not persist a partial union or break pagination.
        incomplete = true
        intArrayOf()
    }
    val count = ids.count { prefs.acceptsGallery(it.toLong()) && excluded.binarySearch(it) < 0 }
    PageEstimate(count, excluded, ids, incomplete)
}

// Resume at the first unconsumed candidate. Never infer this from the number of
// visible rows: hidden galleries may have advanced the cursor much further.
internal suspend fun OnlineRepository.jumpIds(
    index: FeedIndex, offset: Int, prefs: FeedPreferences, estimate: PageEstimate
): IntArray = withContext(Dispatchers.Default) {
    val start = (index.next?.offset ?: index.ids.size) - index.ids.size
    val ids = if (index.next == null) index.ids else {
        val full = estimate.source ?: koreanIds(refresh = estimate.incomplete)
        if (full.size != index.next.total || start < 0 || index.next.offset > full.size ||
            index.ids.indices.any { full[start + it] != index.ids[it] }) throw IndexChanged()
        full
    }
    val from = start + offset
    val blocked = if (estimate.incomplete) {
        val names = prefs.tags.filterValues { it.likeStatus == 0 }.keys - missingFields
        if (names.isEmpty()) null else blockedUnion(names)
    } else null
    val remaining = IntArray(ids.size - from)
    var count = 0
    for (i in from until ids.size) {
        val id = ids[i]
        if (prefs.acceptsGallery(id.toLong()) && !estimate.excludes(id) &&
            (blocked == null || blocked.binarySearch(id) < 0)) remaining[count++] = id
    }
    remaining.copyOf(count)
}

// Shared across searches and refreshes. A change to the set selects a different cache key.
private suspend fun OnlineRepository.blockedUnion(names: Set<String>): IntArray = withContext(Dispatchers.IO) {
    val key = Json.encodeToString(names.sorted())
    blockedCache.get(key, 30 * 60_000L, false, ::decodeUnion) {
        val pending = ConcurrentLinkedQueue(names)
        val union = HashSet<Int>()
        coroutineScope {
            List(minOf(MAX_CDN_REQUESTS, names.size)) {
                async {
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val name = pending.poll() ?: break
                        val matches = try {
                            blockedTagIds(name)
                        } catch (e: OnlineHttpException) {
                            if (e.status == 404 || e.status == 410) continue
                            throw e
                        } catch (_: IllegalArgumentException) {
                            continue
                        }
                        synchronized(union) { for (id in matches) union.add(id) }
                    }
                }
            }.awaitAll()
        }
        val sorted = union.toIntArray().apply { sort() }
        ByteBuffer.allocate((sorted.size + 1) * 4).apply {
            putInt(sorted.size)
            sorted.forEach { putInt(it) }
        }.array()
    }
}

private fun decodeUnion(bytes: ByteArray): IntArray {
    val buffer = ByteBuffer.wrap(bytes)
    if (bytes.size < 4 || bytes.size % 4 != 0 || buffer.int != bytes.size / 4 - 1) {
        throw InvalidResponse("Invalid blocked index length")
    }
    var last = 0
    return IntArray(bytes.size / 4 - 1) {
        val id = buffer.int
        if (id <= last) throw InvalidResponse("Invalid blocked index order")
        last = id
        id
    }
}
