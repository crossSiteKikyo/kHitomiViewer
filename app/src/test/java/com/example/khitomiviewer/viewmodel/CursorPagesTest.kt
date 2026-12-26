package com.example.khitomiviewer.viewmodel

import com.example.khitomiviewer.repository.online.FeedIndex
import com.example.khitomiviewer.repository.online.KoreanCursor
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
