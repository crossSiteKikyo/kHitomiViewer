package com.example.khitomiviewer.viewmodel

import com.example.khitomiviewer.repository.online.FeedIndex
import com.example.khitomiviewer.repository.online.KoreanCursor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal class FeedScroll(var item: Int = 0, var offset: Int = 0)

// A UI page can span several server ranges, or end partway through one.
internal class CursorPages<T>(initial: FeedIndex, private val pageSize: Int) {
    private data class Position(val index: FeedIndex, val offset: Int)
    private class Visit(val start: Position, var scroll: FeedScroll = FeedScroll())

    private val visits = mutableListOf<Visit>()
    private val cache = mutableMapOf<Int, List<T>>()
    private var prefetchJob: Job? = null
    private var next: Position? = Position(initial, 0)
    var number = 0
        private set
    val scroll get() = visits[number - 1].scroll
    val end get() = number == visits.size && next == null

    fun cancelPrefetch() {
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
        fetch: suspend (IntArray) -> List<T>
    ): List<T>? {
        if (destination == number + 1) prefetchJob?.join() else cancelPrefetch()
        currentCoroutineContext().ensureActive()
        val rows = prepare(destination, batchSize, nextIndex, fetch) ?: return null
        if (!restoreScroll) visits[destination - 1].scroll = FeedScroll()
        number = destination
        cache.keys.removeAll { it !in number - 1..number + 1 }
        return rows
    }

    // Preparing a page never changes the displayed page or its scroll position.
    private suspend fun prepare(
        destination: Int,
        batchSize: Int,
        nextIndex: suspend (KoreanCursor) -> FeedIndex,
        fetch: suspend (IntArray) -> List<T>
    ): List<T>? {
        cache[destination]?.let { return it }
        require(destination in 1..(visits.size + 1))
        val visit = visits.getOrNull(destination - 1)
        val start = visit?.start ?: next ?: return null
        var index = start.index
        var offset = start.offset
        val rows = buildList<T> {
            while (size < pageSize) {
                currentCoroutineContext().ensureActive()
                if (offset == index.ids.size) {
                    val cursor = index.next ?: break
                    index = nextIndex(cursor)
                    offset = 0
                    continue
                }
                val count = minOf(batchSize, pageSize - size, index.ids.size - offset)
                addAll(fetch(index.ids.copyOfRange(offset, offset + count)))
                offset += count
            }
        }
        currentCoroutineContext().ensureActive()
        if (visit == null) {
            next = if (offset == index.ids.size && index.next == null) null else Position(index, offset)
            // A fully filtered tail must not replace the last nonempty page.
            if (rows.isEmpty() && number > 0) return null
            visits.add(Visit(start))
        }
        cache[destination] = rows
        return rows
    }
}
