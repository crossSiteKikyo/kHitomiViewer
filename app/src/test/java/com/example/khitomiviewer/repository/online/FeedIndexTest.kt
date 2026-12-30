package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.api.MAX_CDN_REQUESTS
import com.example.khitomiviewer.room.entity.Tag
import com.example.khitomiviewer.room.GalleryState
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

    @Test fun blockedUnionSurvivesReopenAndExpiresOrChangesWithTags() = runBlocking {
        var now = System.currentTimeMillis()
        val calls = AtomicInteger()
        fun repo() = OnlineRepository(OnlineCache(folder.root, now = { now })) { path ->
            calls.incrementAndGet()
            if (path == tagPath("a")) ids(1) else ids(2)
        }
        val index = FeedIndex(intArrayOf(1, 2, 3))
        fun prefs(vararg names: String) = FeedPreferences(emptyMap(),
            names.associateWith { Tag(name = it, likeStatus = 0) }, onlineTypes)
        assertEquals(1, repo().estimatePages(index, prefs("a", "b"), false).candidates)
        assertEquals(1, repo().estimatePages(index, prefs("b", "a"), true).candidates)
        assertEquals(2, calls.get())
        assertEquals(2, repo().estimatePages(index, prefs("a"), false).candidates)
        assertEquals(3, calls.get())
        now += 30 * 60_000L
        assertEquals(1, repo().estimatePages(index, prefs("a", "b"), false).candidates)
        assertEquals(5, calls.get())
    }

    @Test fun failedUnionIsRetriedAndParallelismIsBounded() = runBlocking {
        val index = FeedIndex(intArrayOf(1, 2))
        val prefs = FeedPreferences(emptyMap(), (1..MAX_CDN_REQUESTS * 2).associate {
            "tag$it" to Tag(name = "tag$it", likeStatus = 0)
        }, onlineTypes)
        val active = AtomicInteger()
        val peak = AtomicInteger()
        var unavailable = true
        val repo = OnlineRepository(OnlineCache(folder.root), maxRequests = MAX_CDN_REQUESTS * 2) {
            if (unavailable) throw OnlineHttpException(429)
            val count = active.incrementAndGet()
            peak.updateAndGet { maxOf(it, count) }
            kotlinx.coroutines.delay(20)
            active.decrementAndGet()
            ids(1)
        }
        assertEquals(2, repo.estimatePages(index, prefs, false).candidates)
        unavailable = false
        assertEquals(1, repo.estimatePages(index, prefs, false).candidates)
        assertTrue(peak.get() in 2..MAX_CDN_REQUESTS)
    }

    @Test fun estimatesUseOnlyIndexesAndDeduplicateExclusions() = runBlocking {
        val first = FeedIndex(intArrayOf(6, 5), next = KoreanCursor(2, 6, "v1", 5))
        val prefs = FeedPreferences(
            mapOf(6L to GalleryState(6, 0, 0, 0), 3L to GalleryState(3, 0, 0, 0)),
            listOf("first", "second", "group:null", "missing").associateWith { Tag(name = it, likeStatus = 0) },
            onlineTypes
        )
        val calls = AtomicInteger()
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            calls.incrementAndGet()
            when (path) {
                KOREAN_INDEX -> ids(6, 5, 4, 3, 2, 1)
                tagPath("first") -> ids(5, 3, 99)
                tagPath("second") -> ids(5, 2)
                tagPath("missing") -> throw OnlineHttpException(404)
                else -> error(path)
            }
        }
        assertEquals(6, repo.estimatePages(first, prefs.forMode(FeedMode.SUBSCRIPTIONS), false).candidates)
        assertEquals(6, repo.estimatePages(first, FeedPreferences(emptyMap(), emptyMap(), onlineTypes), false).candidates)
        assertEquals(0, calls.get())
        val result = repo.estimatePages(first, prefs, false)
        assertEquals(2, result.candidates)
        assertTrue(result.excludes(5))
        assertFalse(result.excludes(4))
        assertArrayEquals(intArrayOf(4, 1), repo.jumpIds(first, 2, prefs, result))
        val changed = first.copy(ids = intArrayOf(7, 6))
        assertTrue(runCatching { repo.jumpIds(changed, 2, prefs, result) }.exceptionOrNull() is IndexChanged)
        assertEquals(4, calls.get())
        assertEquals(1, repo.estimatePages(FeedIndex(intArrayOf(1, 2, 3)), prefs, false).candidates)
    }

    @Test fun staleOrUnavailableIndexLeavesRangeEstimateIntact() = runBlocking {
        val first = FeedIndex(intArrayOf(3), next = KoreanCursor(1, 3, "v1", 3))
        val prefs = FeedPreferences(emptyMap(), mapOf("x" to Tag(name = "x", likeStatus = 0)), onlineTypes)
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            assertEquals(KOREAN_INDEX, path)
            ids(4, 3, 2)
        }
        assertEquals(3, repo.estimatePages(first, prefs, false).candidates)
        val offline = OnlineRepository(OnlineCache(folder.newFolder())) { throw OnlineHttpException(429) }
        assertEquals(3, offline.estimatePages(first, prefs, false).candidates)
    }

    @Test fun singleTypeUsesOnlyItsCachedIndexAndRefreshesOnRequest() = runBlocking {
        val calls = AtomicInteger()
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            assertEquals("n/type/gamecg-korean.nozomi", path)
            calls.incrementAndGet()
            ids(3, 9, 3)
        }
        suspend fun latest(refresh: Boolean) = repo.feedIndex(
            FeedMode.LATEST, RankPeriod.WEEK, OnlineSearch(), emptySet(), refresh, setOf("gamecg")
        )
        repeat(2) { assertArrayEquals(intArrayOf(3, 9), latest(false).ids) }
        assertEquals(1, calls.get())
        assertNull(latest(true).next)
        assertEquals(2, calls.get())
    }

    @Test fun typeUnionPreservesEachFeedOrderAndIntersectsSearch() = runBlocking {
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            when (path) {
                KOREAN_INDEX -> ids(8, 1, 4, 7, 2)
                tagPath("type:artistcg") -> ids(4, 8)
                tagPath("type:imageset") -> ids(7, 4)
                tagPath("first") -> ids(1, 7, 8)
                tagPath("second") -> ids(7, 1, 8)
                tagPath("artist:a") -> ids(7, 2, 4, 1)
                "popular/week-korean.nozomi" -> ids(4, 1, 8, 7)
                else -> error(path)
            }
        }
        suspend fun feed(mode: FeedMode, search: OnlineSearch = OnlineSearch()) = repo.feedIndex(
            mode, RankPeriod.WEEK, search, setOf("artist:a"), false, setOf("artistcg", "imageset")
        ).ids
        assertArrayEquals(intArrayOf(8, 4, 7), feed(FeedMode.LATEST))
        assertArrayEquals(intArrayOf(7, 8), feed(FeedMode.LATEST, query))
        assertArrayEquals(intArrayOf(8, 7), feed(FeedMode.RANKING, query))
        assertArrayEquals(intArrayOf(7, 4), feed(FeedMode.SUBSCRIPTIONS))
        assertArrayEquals(intArrayOf(7), feed(FeedMode.SUBSCRIPTIONS, query))
    }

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
