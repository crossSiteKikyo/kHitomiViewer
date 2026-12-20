package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.api.HitomiApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class OnlineRepositoryTest {
    @get:Rule val folder = TemporaryFolder()
    private val sample = byteArrayOf(0, 0, 1, 0, 0, 0, 0, 1)

    @Test fun tagPaths() {
        assertEquals("n/artist/a%20b-korean.nozomi", tagPath("artist:a b"))
        assertEquals("n/series/a%2Fb-korean.nozomi", tagPath("parody:a/b"))
        assertEquals("n/tag/female:glasses-korean.nozomi", tagPath("female:glasses"))
        assertEquals("n/tag/full%20color-korean.nozomi", tagPath("full color"))
    }

    @Test fun invalidRefreshPreservesDiskCache() = runBlocking {
        val cache = OnlineCache(folder.root)
        var body = sample
        val repo = OnlineRepository(cache) { body }
        assertArrayEquals(intArrayOf(256, 1), repo.koreanIds())
        for (bad in listOf(byteArrayOf(), byteArrayOf(1), ByteArray(4), "<html>  ".toByteArray())) {
            body = bad
            assertTrue(runCatching { repo.koreanIds(refresh = true) }.exceptionOrNull() is InvalidResponse)
        }
        val reopened = OnlineRepository(OnlineCache(folder.root)) { error("Unexpected request") }
        assertArrayEquals(intArrayOf(256, 1), reopened.koreanIds())
    }

    @Test fun cacheEvictsOldestAndKeepsLatest() = runBlocking {
        val cache = OnlineCache(folder.root, memoryLimit = 8, diskLimit = 8)
        var calls = 0
        val repo = OnlineRepository(cache) { calls++; sample }
        repo.koreanIds()
        repo.tagIds("artist:test")
        repo.tagIds("artist:test")
        assertEquals(2, calls)
        assertEquals(1, folder.root.listFiles()!!.size)
        repo.koreanIds()
        assertEquals(3, calls)
    }

    @Test fun expiredAndCorruptEntriesAreReplaced() = runBlocking {
        var now = 1000000000L
        var calls = 0
        val repo = OnlineRepository(OnlineCache(folder.root, memoryLimit = 0, now = { now })) {
            calls++
            sample
        }
        repo.koreanIds()
        repo.koreanIds()
        assertEquals(1, calls)
        now += 300000
        repo.koreanIds()
        assertEquals(2, calls)
        folder.root.listFiles()!!.single().writeBytes(byteArrayOf(1))
        repo.koreanIds()
        assertEquals(3, calls)
    }

    @Test fun metadataAndThumbnailsAreSeparate() = runBlocking {
        val paths = mutableListOf<String>()
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            paths.add(path)
            when (path) {
                "galleryblock/42.html" -> """<div class="dj-img-cont"><picture><img data-src="//example.org/a"></picture></div>"""
                else -> """var galleryinfo = {"id":"42","title":"Test","type":"manga","date":"today","extra":1};"""
            }.toByteArray()
        }
        val info = repo.info(42)
        assertEquals(listOf("galleries/42.js"), paths)
        val full = repo.withThumbnails(info)
        assertEquals("https://example.org/a", full.thumb1)
        assertEquals(full.thumb1, full.thumb2)
        assertTrue(runCatching { repo.info(43) }.exceptionOrNull() is InvalidResponse)
    }

    @Test fun concurrentRequestsAreBoundedAndShared() = runBlocking {
        val active = AtomicInteger()
        val peak = AtomicInteger()
        val calls = AtomicInteger()
        val repo = OnlineRepository(OnlineCache(folder.root), 2) {
            calls.incrementAndGet()
            peak.accumulateAndGet(active.incrementAndGet(), ::maxOf)
            delay(30)
            active.decrementAndGet()
            sample
        }
        List(12) { async { repo.tagIds("artist:${it % 6}") } }.awaitAll()
        assertEquals(6, calls.get())
        assertEquals(2, peak.get())
    }

    @Test fun transientErrorsStopAfterThreeAttemptsAndNotFoundDoesNotRetry() = runBlocking {
        var calls = 0
        val repo = OnlineRepository(OnlineCache(folder.root)) {
            calls++
            if (calls <= 3) throw IOException()
            throw OnlineHttpException(404)
        }
        assertTrue(runCatching { repo.koreanIds() }.exceptionOrNull() is IOException)
        assertEquals(3, calls)
        assertTrue(runCatching { repo.koreanIds() }.exceptionOrNull() is OnlineHttpException)
        assertEquals(4, calls)
    }

    @Test fun cancellationReleasesPermit() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val repo = OnlineRepository(OnlineCache(folder.root), 1) {
            if (started.complete(Unit)) awaitCancellation()
            sample
        }
        val job = launch { repo.koreanIds() }
        started.await()
        job.cancelAndJoin()
        assertEquals(2, repo.koreanIds().size)
    }

    @Test fun livePublicIndexAndGallery() {
        assumeTrue(System.getenv("KHITOMI_LIVE") == "1")
        runBlocking {
            val api = HitomiApi()
            try {
                val repo = OnlineRepository(api.hitomiClient, folder.root)
                val ids = repo.koreanIds()
                val type = repo.tagIds("type:doujinshi").toSet()
                val id = ids.first { it in type }
                val info = repo.info(id)
                assertEquals("doujinshi", info.type)
                assertTrue(repo.withThumbnails(info).thumb1.startsWith("https://"))
                println("Korean=${ids.size} type=${type.size}")
                val tags = listOf("full color", "female:glasses")
                val search = OnlineSearch(tags.map { com.example.khitomiviewer.room.entity.Tag(name = it) })
                val both = repo.searchIds(search, false)
                assertTrue(both.isNotEmpty())
                assertTrue(repo.info(both.first()).tagNames().containsAll(tags))
                println("AND candidates=${both.size}")
                val empty = OnlineSearch()
                val subscriptions = repo.feedIndex(FeedMode.SUBSCRIPTIONS, RankPeriod.WEEK, empty, tags.toSet(), false)
                assertEquals(0, subscriptions.failedTags)
                assertTrue(subscriptions.ids.toSet().containsAll(both.toList()))
                assertTrue(repo.info(subscriptions.ids.first()).tagNames().any { it in tags })
                for (period in RankPeriod.entries) {
                    val ranking = repo.feedIndex(FeedMode.RANKING, period, empty, emptySet(), false)
                    assertTrue(ranking.ids.isNotEmpty())
                    assertEquals(repo.popularIds(period).first(), ranking.ids.first())
                    println("${period.key}=${ranking.ids.size}")
                }
            } finally {
                api.hitomiClient.close()
            }
        }
    }
}
