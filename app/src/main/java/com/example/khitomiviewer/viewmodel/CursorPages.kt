package com.example.khitomiviewer.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.khitomiviewer.repository.online.FeedIndex
import com.example.khitomiviewer.repository.online.KoreanCursor
import com.example.khitomiviewer.repository.online.PageEstimate
import com.example.khitomiviewer.repository.online.candidateCount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal class FeedScroll(var item: Int = 0, var offset: Int = 0)
internal const val LAST_PAGE = Int.MAX_VALUE
internal typealias JumpIds = suspend (FeedIndex, Int, PageEstimate) -> IntArray

// A UI page can span several server ranges, or end partway through one.
internal class CursorPages<T>(
    initial: FeedIndex, private val pageSize: Int,
    private val firstBatchSize: Int = 0, private val firstScroll: FeedScroll = FeedScroll()
) {
    private data class Position(val index: FeedIndex, val offset: Int, val limit: Int? = null)
    private class Visit(val start: Position, val filter: PageEstimate?, var scroll: FeedScroll = FeedScroll())

    private var estimation: Job? = null
    private var estimate by mutableStateOf<PageEstimate?>(null)
    val calculating get() = !exact && estimate == null
    private val candidates = initial.candidateCount
    var totalPages by mutableStateOf(pageCount(candidates))
        private set
    var exact by mutableStateOf(false)
        private set

    private fun pageCount(count: Int) = if (count == 0) 0 else 1 + (count - 1) / pageSize

    private fun updateTotal() {
        val pending = next
        exact = pending == null
        totalPages = when {
            pending == null -> visits.size
            pending.index === planned -> visits.size + pageCount(pending.index.ids.size - pending.offset)
            else -> maxOf(visits.size, pageCount(estimate?.candidates ?: candidates))
        }
        if (exact) estimation?.cancel()
    }

    fun refineTotal(scope: CoroutineScope, calculate: suspend () -> PageEstimate) {
        if (exact || estimate != null || estimation?.isActive == true) return
        estimation = scope.launch {
            prefetchJob?.join()
            if (exact) return@launch
            val result = calculate()
            currentCoroutineContext().ensureActive()
            estimate = result
            updateTotal()
        }
    }

    private val visits = mutableListOf<Visit>()
    // A jump creates cursor boundaries for skipped pages, but only displayed pages
    // belong in Android's back stack. Keep the scroll object for each visit.
    private data class Location(val page: Int, val scroll: FeedScroll)
    private val history = ArrayDeque<Location>()
    val backPage get() = history.lastOrNull()?.page
    private val cache = mutableMapOf<Int, List<T>>()
    private var prefetchJob: Job? = null
    private var next: Position? = Position(initial, 0)
    private var planned: FeedIndex? = null
    var number = 0
        private set
    val scroll get() = visits[number - 1].scroll
    val end get() = number == visits.size && next == null

    fun cancelPrefetch() {
        estimation?.cancel()
        estimation = null
        cancelNextPage()
    }

    private fun cancelNextPage() {
        prefetchJob?.cancel()
        prefetchJob = null
    }

    // Keep navigation and cache updates on the caller's main scope. The repository handles IO.
    fun prefetchNext(
        scope: CoroutineScope,
        batchSize: Int,
        nextIndex: suspend (KoreanCursor) -> FeedIndex,
        onEnd: () -> Unit,
        fetch: suspend (IntArray) -> List<T>
    ) {
        val destination = number + 1
        if (number == 0 || end || destination in cache || prefetchJob?.isActive == true) return
        prefetchJob = scope.launch {
            try {
                prepare(destination, batchSize, nextIndex, fetch)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A foreground move can retry from the same cursor.
                return@launch
            }
            if (end) onEnd()
        }
    }

    suspend fun move(
        destination: Int,
        batchSize: Int,
        nextIndex: suspend (KoreanCursor) -> FeedIndex,
        restoreScroll: Boolean = destination < number,
        onPreview: ((List<T>) -> Unit)? = null,
        jumpIds: JumpIds? = null,
        fetch: suspend (IntArray) -> List<T>
    ): List<T>? {
        if (destination == number + 1) prefetchJob?.join() else cancelNextPage()
        currentCoroutineContext().ensureActive()
        val initial = number == 0
        val target = when {
            destination == LAST_PAGE && exact -> visits.size
            destination > visits.size + 1 -> {
                val pending = next ?: return null
                val filtered = if (pending.index === planned) pending else {
                    val ids = checkNotNull(jumpIds)(pending.index, pending.offset, checkNotNull(estimate))
                    Position(FeedIndex(ids), 0)
                }
                seek(destination, filtered, batchSize, nextIndex, fetch)
            }
            else -> destination
        }
        val rows = prepare(target, batchSize, nextIndex, fetch, onPreview) ?: return null
        if (target != number) {
            val returning = restoreScroll && target == backPage
            if (!initial && !returning) history.addLast(Location(number, scroll))
            visits[target - 1].scroll = when {
                returning -> history.removeLast().scroll
                initial -> firstScroll
                restoreScroll -> visits[target - 1].scroll
                else -> FeedScroll()
            }
        }
        number = target
        cache.keys.removeAll { it !in number - 1..number + 1 }
        return rows
    }

    // Keep existing cursor boundaries. Skipped pages share the ordered ID array
    // and have an exclusive upper bound so a deleted item cannot cause overlap.
    private suspend fun seek(
        destination: Int, tail: Position, batchSize: Int,
        nextIndex: suspend (KoreanCursor) -> FeedIndex, fetch: suspend (IntArray) -> List<T>
    ): Int {
        val index = tail.index
        var available = index.ids.size - tail.offset
        while (available > 0) {
            val skip = minOf(destination - visits.size - 1, (available - 1) / pageSize)
            val start = tail.offset + skip * pageSize
            val position = Position(index, start, tail.offset + available)
            val (rows, after) = readPage(position, null, batchSize, nextIndex, fetch, null)
            if (rows.isEmpty()) {
                // The requested tail may consist entirely of deleted/hidden galleries.
                available = start - tail.offset
                continue
            }
            currentCoroutineContext().ensureActive()
            for (i in 0 until skip) {
                val offset = tail.offset + i * pageSize
                visits.add(Visit(Position(index, offset, offset + pageSize), null))
            }
            visits.add(Visit(position, null))
            cache[visits.size] = rows
            planned = index
            next = after
            updateTotal()
            return visits.size
        }
        next = null
        updateTotal()
        return visits.size
    }

    // Preparing a page never changes the displayed page or its scroll position.
    private suspend fun prepare(
        destination: Int,
        batchSize: Int,
        nextIndex: suspend (KoreanCursor) -> FeedIndex,
        fetch: suspend (IntArray) -> List<T>,
        onPreview: ((List<T>) -> Unit)? = null
    ): List<T>? {
        cache[destination]?.let { return it }
        require(destination in 1..(visits.size + 1))
        val visit = visits.getOrNull(destination - 1)
        val start = visit?.start ?: next ?: return null
        // Keep the same filter when reconstructing a page evicted from the cache.
        val filter = if (visit == null) estimate else visit.filter
        val (rows, after) = readPage(start, filter, batchSize, nextIndex, fetch, onPreview)
        if (visit == null) {
            next = after
            if (rows.isEmpty() && number > 0) {
                updateTotal()
                return null
            }
            visits.add(Visit(start, filter))
            updateTotal()
        }
        cache[destination] = rows
        return rows
    }

    private suspend fun readPage(
        start: Position, filter: PageEstimate?, batchSize: Int,
        nextIndex: suspend (KoreanCursor) -> FeedIndex, fetch: suspend (IntArray) -> List<T>,
        onPreview: ((List<T>) -> Unit)?
    ): Pair<List<T>, Position?> {
        var index = start.index
        var offset = start.offset
        var preview = onPreview.takeIf { number == 0 && firstBatchSize > 0 }
        var limit = if (preview != null) firstBatchSize else batchSize
        val rows = buildList<T> {
            while (size < pageSize) {
                currentCoroutineContext().ensureActive()
                if (offset == start.limit) break
                if (offset == index.ids.size) {
                    val cursor = index.next ?: break
                    index = nextIndex(cursor)
                    offset = 0
                    continue
                }
                val count = minOf(limit, pageSize - size, (start.limit ?: index.ids.size) - offset)
                limit = batchSize
                val ids = index.ids.copyOfRange(offset, offset + count)
                val visible = if (filter == null) ids else ids.filterNot(filter::excludes).toIntArray()
                if (visible.isNotEmpty()) addAll(fetch(visible))
                offset += count
                if (preview != null && isNotEmpty() && size < pageSize) {
                    currentCoroutineContext().ensureActive()
                    preview?.invoke(toList())
                    preview = null
                }
            }
        }
        currentCoroutineContext().ensureActive()
        val exhausted = offset == start.limit || (offset == index.ids.size && index.next == null)
        return rows to if (exhausted) null else Position(index, offset, start.limit)
    }
}
