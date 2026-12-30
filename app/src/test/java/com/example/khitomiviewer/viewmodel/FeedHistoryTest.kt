package com.example.khitomiviewer.viewmodel

import com.example.khitomiviewer.repository.online.FeedIndex
import com.example.khitomiviewer.repository.online.FeedMode
import com.example.khitomiviewer.repository.online.OnlineSearch
import com.example.khitomiviewer.repository.online.RankPeriod
import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FeedHistoryTest {
    @Test fun backWalksSearchPagesThenRestoresOriginalPagesAndScroll() = runBlocking {
        val history = FeedHistory()
        val query = OnlineSearch(tags = listOf(Tag("female:big breasts")))
        val pagers = mutableMapOf<OnlineSearch, CursorPages<Int>>()
        suspend fun show(page: Int) {
            val session = history.current
            val pager = pagers.getOrPut(session.search) {
                CursorPages(FeedIndex(IntArray(6) { it }), 2)
            }
            pager.move(page, 2, { error("Unexpected range") }) { it.toList() }
            session.active.pageNumber = pager.number
            session.active.backPage = pager.backPage
            session.active.scroll = pager.scroll
        }
        for (queryIndex in 0..1) {
            if (queryIndex == 1) history.submit(query)
            for (page in 1..3) {
                show(page)
                history.current.active.scroll.offset = queryIndex * 100 + page
            }
        }
        for (expected in listOf(102, 101, 3, 2, 1)) {
            assertTrue(history.canGoBack)
            var previous: Int? = null
            history.back { previous = it }
            previous?.let { show(it) }
            assertEquals(if (expected > 100) query else OnlineSearch(), history.current.search)
            assertEquals(expected % 100, history.current.active.pageNumber)
            assertEquals(expected, history.current.active.scroll.offset)
        }
        assertFalse(history.canGoBack)
    }

    @Test fun nestedSearchesKeepOriginalTabAndRankingPeriod() {
        val history = FeedHistory()
        val original = history.current
        original.select(FeedMode.RANKING, RankPeriod.MONTH)
        val ranking = original.active
        original.select(FeedMode.SUBSCRIPTIONS, original.period)
        original.active.scroll.offset = 44
        val first = OnlineSearch(keywords = "first")
        history.submit(first)
        history.submit(first)
        history.current.select(FeedMode.RANKING, RankPeriod.TODAY)
        history.submit(OnlineSearch(gid = 123))
        history.back { fail() }
        assertEquals(first, history.current.search)
        assertEquals(RankPeriod.TODAY, history.current.period)
        history.back { fail() }
        assertSame(original, history.current)
        assertEquals(FeedMode.SUBSCRIPTIONS, original.mode)
        assertEquals(44, original.active.scroll.offset)
        history.back { fail() }
        assertSame(ranking, history.current.active)
        assertEquals(RankPeriod.MONTH, history.current.period)
        assertFalse(history.canGoBack)
    }

    @Test fun settingsChangeInvalidatesSavedPageBoundaries() {
        val history = FeedHistory()
        history.current.active.pageNumber = 3
        history.current.active.backPage = 2
        history.submit(OnlineSearch(keywords = "test"))
        history.resetFeeds(home = true, subscriptions = true)
        history.back { fail() }
        assertEquals(1, history.current.active.pageNumber)
        assertFalse(history.canGoBack)
    }
}
