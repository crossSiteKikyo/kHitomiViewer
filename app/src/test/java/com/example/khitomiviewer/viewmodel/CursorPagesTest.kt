package com.example.khitomiviewer.viewmodel

import com.example.khitomiviewer.repository.online.FeedIndex
import com.example.khitomiviewer.repository.online.KoreanCursor
import com.example.khitomiviewer.repository.online.PageEstimate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class CursorPagesTest {
    private val noRange: suspend (KoreanCursor) -> FeedIndex = { error("Unexpected range") }

    @Test fun backFromLastRestoresThePageActuallyVisitedEvenAfterPrefetch() = runBlocking {
        val pages = CursorPages<Int>(FeedIndex(IntArray(74899) { it + 1 }), 50)
        val plan: JumpIds = { index, offset, _ -> index.ids.copyOfRange(offset, index.ids.size) }
        suspend fun go(page: Int, restore: Boolean = false) {
            pages.move(page, 25, noRange, restore, jumpIds = plan) { it.toList() }
        }
        go(1)
        pages.scroll.offset = 180
        pages.prefetchNext(this, 25, noRange, { fail() }) { it.toList() }
        pages.refineTotal(this) { PageEstimate(74899) }
        yield()
        assertNull(pages.backPage)
        go(LAST_PAGE)
        assertEquals(1498, pages.number)
        assertEquals(1, pages.backPage)
        val failure = runCatching {
            pages.move(1, 25, noRange, true) { throw IOException() }
        }
        assertTrue(failure.exceptionOrNull() is IOException)
        assertEquals(1, pages.backPage)
        go(checkNotNull(pages.backPage), true)
        assertEquals(1, pages.number)
        assertEquals(180, pages.scroll.offset)
        assertNull(pages.backPage)

        go(350)
        pages.scroll.offset = 79
        go(12)
        go(LAST_PAGE)
        for (expected in listOf(12, 350, 1)) {
            assertEquals(expected, pages.backPage)
            go(checkNotNull(pages.backPage), true)
            if (expected == 350) assertEquals(79, pages.scroll.offset)
        }
        assertNull(pages.backPage)
    }

    @Test fun directJumpSkipsDetailsPreservesOrderAndConfirmsLastPage() = runBlocking {
        val ids = (1000 downTo 1).toList()
        val pages = CursorPages<Int>(FeedIndex(ids.toIntArray()), 25)
        val requests = mutableListOf<Int>()
        var plans = 0
        suspend fun go(to: Int) = pages.move(to, 20, noRange, jumpIds = { index, offset, _ ->
            plans++
            index.ids.copyOfRange(offset, index.ids.size)
        }) { batch ->
            requests.addAll(batch.toList())
            batch.filter { it != 943 && it != 3 }
        }
        go(1)
        pages.refineTotal(this) { PageEstimate(ids.size) }
        yield()
        requests.clear()
        assertEquals(ids.subList(225, 250), go(10))
        assertEquals(ids.subList(225, 250), requests)
        assertFalse(pages.exact)
        assertEquals(ids.subList(50, 75).filter { it != 943 }, go(3))
        assertEquals(ids.subList(75, 100), go(4))
        requests.clear()
        assertEquals(ids.takeLast(25).filter { it != 3 }, go(LAST_PAGE))
        assertEquals(ids.takeLast(25), requests)
        assertTrue(pages.end)
        assertTrue(pages.exact)
        assertEquals(40, pages.number)
        assertEquals(40, pages.totalPages)
        assertEquals(ids.subList(950, 975), go(39))
        assertFalse(pages.end)
        assertTrue(pages.exact)
        assertEquals(ids.take(25), go(1))
        assertEquals(ids.takeLast(25).filter { it != 3 }, go(LAST_PAGE))
        assertEquals(1, plans)
    }

    @Test fun failedJumpKeepsCursorAndLastSkipsDeletedTail() = runBlocking {
        val pages = CursorPages<Int>(FeedIndex((1..11).toList().toIntArray()), 3)
        val plan: JumpIds = { index, offset, _ -> index.ids.drop(offset).toIntArray() }
        pages.move(1, 3, noRange) { it.toList() }
        pages.scroll.offset = 87
        pages.refineTotal(this) { PageEstimate(11) }
        yield()
        val failure = runCatching {
            pages.move(LAST_PAGE, 3, noRange, jumpIds = plan) { throw IOException() }
        }
        assertTrue(failure.exceptionOrNull() is IOException)
        assertEquals(1, pages.number)
        assertEquals(87, pages.scroll.offset)
        assertFalse(pages.exact)
        assertEquals(listOf(4, 5, 6), pages.move(2, 3, noRange) { it.toList() })
        val last = pages.move(LAST_PAGE, 3, noRange, jumpIds = plan) { it.filter { id -> id < 10 } }
        assertEquals(listOf(7, 8, 9), last)
        assertEquals(3, pages.number)
        assertTrue(pages.exact)
        assertTrue(pages.end)
    }

    @Test fun previewKeepsPageBoundariesAndScrollAfterFiltering() = runBlocking {
        val scroll = FeedScroll()
        val pages = CursorPages<Int>(FeedIndex((1..14).toList().toIntArray()), 5, 3, scroll)
        val fetched = mutableListOf<List<Int>>()
        val previews = mutableListOf<List<Int>>()
        suspend fun load(number: Int) = pages.move(number, 4, noRange, onPreview = {
            previews.add(it)
            scroll.offset = 41
        }) { ids ->
            fetched.add(ids.toList())
            ids.filter { it != 2 }
        }
        assertEquals(listOf(1, 3, 4, 5, 6), load(1))
        assertSame(scroll, pages.scroll)
        assertEquals(41, pages.scroll.offset)
        assertEquals(listOf(7, 8, 9, 10, 11), load(2))
        assertEquals(listOf(listOf(1, 3)), previews)
        assertEquals(listOf(3, 3, 4, 1), fetched.map { it.size })
        assertEquals((1..11).toList(), fetched.flatten())
        load(1)
        assertEquals(41, pages.scroll.offset)
    }

    @Test fun emptyFirstBatchAndFailedRemainderDoNotAdvanceCursor() = runBlocking {
        val pages = CursorPages<Int>(FeedIndex((1..9).toList().toIntArray()), 5, 2)
        val previews = mutableListOf<List<Int>>()
        val failure = runCatching {
            pages.move(1, 3, noRange, onPreview = { previews.add(it) }) {
                if (it.first() == 6) throw IOException()
                it.filter { id -> id > 2 }
            }
        }
        assertTrue(failure.exceptionOrNull() is IOException)
        assertEquals(listOf(listOf(3, 4, 5)), previews)
        assertEquals(0, pages.number)
        assertEquals((3..7).toList(), pages.move(1, 3, noRange) { it.filter { id -> id > 2 } })
    }

    @Test fun goingBackKeepsOneRunningEstimate() = runBlocking {
        val pages = CursorPages<Int>(FeedIndex(IntArray(12) { it }), 2)
        pages.move(1, 2, noRange) { it.toList() }
        pages.move(2, 2, noRange) { it.toList() }
        val result = CompletableDeferred<PageEstimate>()
        pages.refineTotal(this) { result.await() }
        yield()
        pages.move(1, 2, noRange) { error("Cache miss") }
        pages.refineTotal(this) { error("Duplicate calculation") }
        assertTrue(pages.calculating)
        result.complete(PageEstimate(8))
        yield()
        assertFalse(pages.calculating)
        assertEquals(4, pages.totalPages)
    }

    @Test fun estimateWaitsForPrefetchAndFinalCountSurvivesNavigation() = runBlocking {
        val pages = CursorPages<Int>(FeedIndex((1..9).toList().toIntArray()), 2)
        pages.move(1, 2, noRange) { it.toList() }
        assertEquals(5, pages.totalPages)
        assertFalse(pages.exact)
        val ready = CompletableDeferred<Unit>()
        pages.prefetchNext(this, 2, noRange, { fail() }) { ready.await(); it.toList() }
        val started = CompletableDeferred<Unit>()
        pages.refineTotal(this) {
            started.complete(Unit)
            PageEstimate(7, intArrayOf(5, 7))
        }
        yield()
        assertFalse(started.isCompleted)
        ready.complete(Unit)
        started.await()
        assertEquals(4, pages.totalPages)
        assertEquals(listOf(3, 4), pages.move(2, 2, noRange) { error("Cache miss") })
        val fetched = mutableListOf<Int>()
        assertEquals(listOf(6, 8), pages.move(3, 2, noRange) { fetched.addAll(it.toList()); it.toList() })
        assertEquals(listOf(6, 8), fetched)
        assertNull(pages.move(4, 2, noRange) { emptyList() })
        assertTrue(pages.exact)
        assertEquals(3, pages.totalPages)
        pages.move(1, 2, noRange) { it.toList() }
        assertFalse(pages.end)
        assertTrue(pages.exact)
        assertEquals(3, pages.totalPages)
    }

    @Test fun rangeTotalAndCancelledEstimateDoNotBlockNavigation() = runBlocking {
        val first = FeedIndex(intArrayOf(1, 2, 3, 4), next = KoreanCursor(4, 101, "v1", 4))
        val pages = CursorPages<Int>(first, 2)
        pages.move(1, 2, noRange) { it.toList() }
        pages.refineTotal(this) { awaitCancellation() }
        yield()
        assertEquals(listOf(3, 4), pages.move(2, 2, noRange) { it.toList() })
        pages.cancelPrefetch()
        assertEquals(51, pages.totalPages)
        pages.refineTotal(this) { PageEstimate(1) }
        yield()
        assertEquals(2, pages.totalPages)
    }

    @Test fun preparesOnlyOnePageAndKeepsScrollUntilNavigation() = runBlocking {
        val pages = CursorPages<Int>(FeedIndex(IntArray(8) { it }), 2)
        pages.move(1, 2, noRange) { it.toList() }
        pages.scroll.offset = 37
        val fetched = mutableListOf<Int>()
        repeat(2) {
            pages.prefetchNext(this, 2, noRange, { fail() }) { ids ->
                fetched.addAll(ids.toList())
                ids.toList()
            }
            yield()
        }
        assertEquals(listOf(2, 3), fetched)
        assertEquals(1, pages.number)
        assertEquals(37, pages.scroll.offset)
        assertEquals(listOf(2, 3), pages.move(2, 2, noRange) { error("Cache miss") })
        assertEquals(listOf(4, 5), pages.move(3, 2, noRange) { it.toList() })
    }

    @Test fun nextWaitsForTheSameInFlightRequestAcrossRanges() = runBlocking {
        val cursor = KoreanCursor(3, 4, "v1", 3)
        val pages = CursorPages<Int>(FeedIndex(intArrayOf(1, 2, 3), next = cursor), 2)
        pages.move(1, 2, noRange) { it.toList() }
        val response = CompletableDeferred<FeedIndex>()
        pages.prefetchNext(this, 2, { response.await() }, { fail() }) { it.toList() }
        yield()
        val move = async(start = CoroutineStart.UNDISPATCHED) {
            pages.move(2, 2, noRange) { error("Duplicate batch") }
        }
        assertFalse(move.isCompleted)
        response.complete(FeedIndex(intArrayOf(4)))
        assertEquals(listOf(3, 4), move.await())
        assertTrue(pages.end)
        pages.prefetchNext(this, 2, noRange, { fail() }) { error("Past the end") }
    }

    @Test fun failedPrefetchIsRetriedFromTheOriginalPosition() = runBlocking {
        val pages = CursorPages<Int>(FeedIndex(IntArray(4) { it }), 2)
        pages.move(1, 2, noRange) { it.toList() }
        pages.prefetchNext(this, 1, noRange, { fail() }) {
            if (it.first() == 3) throw IOException()
            it.toList()
        }
        yield()
        assertFalse(pages.end)
        assertEquals(listOf(2, 3), pages.move(2, 2, noRange) { it.toList() })
    }

    @Test fun cancellingPrefetchLeavesCursorAvailableAndFilteredTailSignalsEnd() = runBlocking {
        val pages = CursorPages<Int>(FeedIndex(IntArray(4) { it }), 2)
        pages.move(1, 2, noRange) { it.toList() }
        pages.prefetchNext(this, 2, noRange, { fail() }) { awaitCancellation() }
        yield()
        pages.cancelPrefetch()
        var ended = false
        pages.prefetchNext(this, 2, noRange, { ended = true }) {
            assertEquals(listOf(2, 3), it.toList())
            emptyList()
        }
        yield()
        assertTrue(ended)
        assertTrue(pages.end)
        assertEquals(1, pages.number)
    }

    @Test fun fillsVisiblePagesAcrossRangesWithoutSkippingIds() = runBlocking {
        val cursor = KoreanCursor(40, 222, "v1", 40)
        for (size in listOf(25, 50, 100)) {
            val pages = CursorPages<Int>(FeedIndex((1..40).toList().toIntArray(), next = cursor), size)
            val seen = mutableListOf<Int>()
            do {
                val rows = pages.move(pages.number + 1, 20, {
                    assertEquals(cursor, it)
                    FeedIndex((41..222).toList().toIntArray())
                }) { ids -> ids.filter { it % 2 == 0 } }!!
                if (!pages.end) assertEquals(size, rows.size)
                seen.addAll(rows)
            } while (!pages.end)
            assertEquals((2..222 step 2).toList(), seen)
        }
    }

    @Test fun cachesAdjacentPagesAndRestoresOnlyBackwardScroll() = runBlocking {
        val pages = CursorPages<Int>(FeedIndex(IntArray(10) { it }), 2)
        var calls = 0
        suspend fun move(page: Int, restore: Boolean = page < pages.number) =
            pages.move(page, 2, noRange, restore) { calls++; it.toList() }
        move(1)
        pages.scroll.item = 2
        move(2)
        pages.scroll.offset = 53
        move(3)
        pages.scroll.item = 1
        assertEquals(listOf(2, 3), move(2))
        assertEquals(53, pages.scroll.offset)
        assertEquals(listOf(4, 5), move(3))
        assertEquals(0, pages.scroll.item)
        assertEquals(3, calls)
        assertEquals(listOf(0, 1), move(1, restore = false))
        assertEquals(0, pages.scroll.item)
        assertEquals(4, calls)
        assertEquals(listOf(2, 3), move(2))
        assertEquals(0, pages.scroll.offset)
    }

    @Test fun failedBatchDoesNotAdvanceTheCursor() = runBlocking {
        val pages = CursorPages<Int>(FeedIndex(IntArray(6) { it }), 3)
        pages.move(1, 2, noRange) { it.toList() }
        try {
            pages.move(2, 2, noRange) {
                if (it.first() == 5) throw IOException()
                it.toList()
            }
            fail("Expected a failed request")
        } catch (_: IOException) {
            assertEquals(1, pages.number)
            assertFalse(pages.end)
        }
        assertEquals(listOf(3, 4, 5), pages.move(2, 2, noRange) { it.toList() })
        assertTrue(pages.end)
    }

    @Test fun filteredTailKeepsLastPageAndEmptySearchStillFinishes() = runBlocking {
        val pages = CursorPages<Int>(FeedIndex(intArrayOf(1, 2, 3, 4)), 2)
        pages.move(1, 2, noRange) { it.toList() }
        assertNull(pages.move(2, 2, noRange) { emptyList() })
        assertEquals(1, pages.number)
        assertTrue(pages.end)
        val empty = CursorPages<Int>(FeedIndex(intArrayOf()), 50)
        assertEquals(emptyList<Int>(), empty.move(1, 25, noRange) { error("No candidates") })
        assertTrue(empty.end)
    }

    @Test fun cancellingPageLoadOnTabChangeKeepsThePreviousPosition() = runBlocking {
        val pages = CursorPages<Int>(FeedIndex(IntArray(6) { it }), 2)
        pages.move(1, 2, noRange) { it.toList() }
        pages.scroll.offset = 81
        val loading = launch(start = CoroutineStart.UNDISPATCHED) {
            pages.move(2, 1, noRange) {
                if (it.first() == 3) awaitCancellation()
                it.toList()
            }
        }
        loading.cancelAndJoin()
        assertEquals(1, pages.number)
        assertEquals(81, pages.scroll.offset)
        assertEquals(listOf(2, 3), pages.move(2, 2, noRange) { it.toList() })
    }
}
