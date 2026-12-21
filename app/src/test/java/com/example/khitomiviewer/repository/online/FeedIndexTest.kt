package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

class FeedIndexTest {
    @get:Rule val folder = TemporaryFolder()

    private fun ids(vararg values: Int) =
        ByteBuffer.allocate(values.size * 4).apply { values.forEach { putInt(it) } }.array()

    private val query = OnlineSearch(listOf(Tag(name = "first"), Tag(name = "second")))

    @Test fun latestUsesFullBatchesFromTheFirstRequest() {
        assertEquals(25, FeedMode.LATEST.batchSize(initial = true))
        assertEquals(25, FeedMode.LATEST.batchSize(initial = false))
        for (mode in listOf(FeedMode.SUBSCRIPTIONS, FeedMode.RANKING)) {
            assertEquals(6, mode.batchSize(initial = true))
            assertEquals(20, mode.batchSize(initial = false))
        }
    }

    @Test fun latestPassesThroughTheEntireServerIndex() = runBlocking {
        val repo = OnlineRepository(OnlineCache(folder.root), fetchPage = { offset ->
            assertEquals(0, offset)
            KoreanPage(intArrayOf(4, 8, 4, 1), 4, "v1")
        }) { error("Unexpected full index request") }
        val home = repo.feedIndex(FeedMode.LATEST, RankPeriod.WEEK, OnlineSearch(), emptySet(), false)
        assertArrayEquals(intArrayOf(4, 8, 4, 1), home.ids)
        val missing = OnlineSearch(listOf(Tag(name = "group:null")))
        assertArrayEquals(home.ids, repo.feedIndex(FeedMode.LATEST, RankPeriod.WEEK, missing, emptySet(), false).ids)
    }

    @Test fun tagSearchUsesFirstSelectedIndexOrderEvenWhenItIsLarger() = runBlocking {
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            when (path) {
                tagPath("first") -> ids(4, 8, 4, 1, 7, 5)
                tagPath("second") -> ids(7, 4, 8, 3)
                tagPath("third") -> ids(8, 4)
                else -> error(path)
            }
        }
        assertArrayEquals(intArrayOf(4, 8, 1, 7, 5), repo.searchIds(OnlineSearch(query.tags.take(1)), false))
        assertArrayEquals(intArrayOf(4, 8, 7), repo.searchIds(query, false))
        assertArrayEquals(intArrayOf(7, 4, 8), repo.searchIds(OnlineSearch(query.tags.reversed()), false))
        assertArrayEquals(intArrayOf(4, 8), repo.searchIds(OnlineSearch(query.tags + Tag(name = "third")), false))
    }

    @Test fun directGalleryIdNeedsNoIndexAndRespectsRankingMembership() = runBlocking {
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            assertEquals("popular/week-korean.nozomi", path)
            ids(5, 2, 1)
        }
        val direct = OnlineSearch(gid = 8)
        assertArrayEquals(intArrayOf(8), repo.searchIds(direct, false))
        assertTrue(repo.feedIndex(FeedMode.RANKING, RankPeriod.WEEK, direct, emptySet(), false).ids.isEmpty())
    }

    @Test fun rankPreservesFirstOccurrenceAndAppliesIntersection() = runBlocking {
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            when (path) {
                "popular/week-korean.nozomi" -> ids(4, 8, 3, 8, 7, 9)
                tagPath("first") -> ids(9, 7, 3, 4)
                tagPath("second") -> ids(7, 4, 8, 9)
                else -> error(path)
            }
        }
        val result = repo.feedIndex(FeedMode.RANKING, RankPeriod.WEEK, query, emptySet(), false)
        assertArrayEquals(intArrayOf(4, 7, 9), result.ids)
    }

    @Test fun subscriptionsDistinguishEmptyPartialAndFailedAndRetryOnlyMisses() = runBlocking {
        val calls = AtomicInteger()
        var available = false
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            calls.incrementAndGet()
            if (path == tagPath("missing")) {
                if (!available) throw OnlineHttpException(404)
                ids(5, 6)
            } else ids(4, 6, 4)
        }
        suspend fun subscriptions(tags: Set<String>) =
            repo.feedIndex(FeedMode.SUBSCRIPTIONS, RankPeriod.WEEK, OnlineSearch(), tags, false)

        assertTrue(subscriptions(emptySet()).ids.isEmpty())
        assertEquals(0, calls.get())
        assertTrue(runCatching { subscriptions(setOf("missing")) }.exceptionOrNull() is SubscriptionUnavailable)
        val liked = (1..102).map { "artist:test$it" }.toSet() + "missing"
        val partial = subscriptions(liked)
        assertEquals(1, partial.failedTags)
        assertArrayEquals(intArrayOf(6, 4), partial.ids)
        assertEquals(104, calls.get())
        available = true
        val restored = subscriptions(liked)
        assertEquals(0, restored.failedTags)
        assertArrayEquals(intArrayOf(6, 5, 4), restored.ids)
        assertEquals(105, calls.get())
    }
}
