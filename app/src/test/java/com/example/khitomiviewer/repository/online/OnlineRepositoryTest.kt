package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.api.HitomiApi
import com.example.khitomiviewer.api.newHttpClient
import com.example.khitomiviewer.room.GalleryState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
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
        assertEquals("n/group/%ED%95%9C%23%3F%25-korean.nozomi", tagPath("group:한#?%"))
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

    @Test fun firstAndMiddleHashesReplaceHtmlEvenOnRefresh() = runBlocking {
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            assertEquals("galleries/42.js", path)
            val files = (1..4).joinToString { page ->
                """{"name":"$page.jpg","width":$page,"height":2,"hash":"${"a".repeat(61)}6d$page"}"""
            }
            """var galleryinfo = {"id":"42","title":"Test","type":"manga","date":"today","files":[$files]}""".toByteArray()
        }
        val info = repo.info(42)
        fun url(page: Int) = "https://tn.gold-usergeneratedcontent.net/webpbigtn/$page/6d/${"a".repeat(61)}6d$page.webp"
        for (size in 1..4) {
            val full = repo.withThumbnails(info.copy(files = info.files.take(size)), refresh = true)
            assertEquals(0.5f, full.thumb1Ratio, 0f)
            assertEquals(listOf(0.5f, 1f, 1f, 1.5f)[size - 1], full.thumb2Ratio, 0f)
            assertEquals(url(1), full.thumb1)
            assertEquals(url(listOf(1, 2, 2, 3)[size - 1]), full.thumb2)
        }
        val row = repo.libraryItem(GalleryState(42, 2, 0, 0), emptyMap()).row!!
        assertEquals(url(1), row.thumb1)
        assertEquals(url(3), row.thumb2)
        assertEquals(0.5f, row.thumb1Ratio, 0f)
        assertEquals(1.5f, row.thumb2Ratio, 0f)
        val invalid = info.files.first().copy(width = 0)
        val fallback = repo.withThumbnails(info.copy(files = listOf(invalid, invalid.copy(width = 1, height = -1))))
        assertEquals(0.75f, fallback.thumb1Ratio, 0f)
        assertEquals(0.75f, fallback.thumb2Ratio, 0f)
    }

    @Test fun missingFilesFallBackToHtml() = runBlocking {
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
        assertEquals(0.75f, full.thumb1Ratio, 0f)
        assertEquals(full.thumb1Ratio, full.thumb2Ratio, 0f)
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

    @Test fun livePageEstimateWithBlockedTags() {
        assumeTrue(System.getenv("KHITOMI_LIVE") == "1")
        runBlocking {
            val client = newHttpClient()
            try {
                val repo = OnlineRepository(HitomiApi(client), folder.root)
                val first = repo.latestPage(null, true)
                val tags = listOf("full color", "female:glasses").associateWith {
                    com.example.khitomiviewer.room.entity.Tag(name = it, likeStatus = 0)
                }
                val prefs = FeedPreferences(emptyMap(), tags, onlineTypes)
                val result = repo.estimatePages(first, prefs, false)
                val blocked = tags.keys.flatMap { repo.tagIds(it).toList() }.toSet()
                val ids = repo.koreanIds()
                assertEquals(ids.size, first.candidateCount)
                assertEquals(ids.count { it !in blocked }, result.candidates)
                assertTrue(result.candidates in 1 until ids.size)
                println("candidates=${ids.size} filtered=${result.candidates}")
            } finally {
                client.connectionPool.evictAll()
                client.dispatcher.executorService.shutdown()
            }
        }
    }

    @Test fun liveTypeIndexesMatchGalleryDetails() {
        assumeTrue(System.getenv("KHITOMI_LIVE") == "1")
        runBlocking {
            val client = newHttpClient()
            try {
                val repo = OnlineRepository(HitomiApi(client), folder.root)
                for (type in listOf("artistcg", "gamecg", "imageset")) {
                    val index = repo.feedIndex(
                        FeedMode.LATEST, RankPeriod.WEEK, OnlineSearch(), emptySet(), true, setOf(type)
                    )
                    val batch = index.ids.take(FeedMode.LATEST.batchSize(initial = true)).toIntArray()
                    val prefs = FeedPreferences(emptyMap(), emptyMap(), onlineTypes.filterKeys { it == type })
                    val rows = fetchRows(repo, batch, prefs, false)
                    println("$type count=${index.ids.size} visible=${rows.size}/${batch.size}")
                    assertTrue(rows.isNotEmpty())
                    assertEquals(batch.toList(), rows.map { it.gId.toInt() })
                }
            } finally {
                client.connectionPool.evictAll()
                client.dispatcher.executorService.shutdown()
            }
        }
    }

    @Test fun liveCompareThumbnailPaths() {
        assumeTrue(System.getenv("KHITOMI_LIVE") == "1")
        runBlocking {
            val client = newHttpClient()
            try {
                val repo = OnlineRepository(HitomiApi(client), folder.root)
                val ids = repo.koreanIds()
                suspend fun batch(ids: List<Int>, html: Boolean) = coroutineScope {
                    ids.map { id ->
                        async {
                            val info = repo.info(id, refresh = true)
                            if (html) {
                                val urls = repo.thumbnails(id, refresh = true)
                                listOf(urls.first(), urls.last())
                            } else {
                                val full = repo.withThumbnails(info, refresh = true)
                                listOf(full.thumb1, full.thumb2)
                            }
                        }
                    }.awaitAll()
                }
                // Warm up both parsers and connections, then alternate the order of paired runs.
                batch(ids.take(10), true)
                batch(ids.take(10), false)
                for ((index, group) in ids.slice(10 until 50).chunked(10).withIndex()) {
                    val results = listOf(index % 2 == 0, index % 2 != 0).map { html ->
                        val start = System.nanoTime()
                        val urls = batch(group, html)
                        println("round=$index html=$html ms=${(System.nanoTime() - start) / 1_000_000}")
                        urls.map { pair -> pair.map { it.substringAfter("/webpbigtn/") } }
                    }
                    assertEquals(results.first(), results.last())
                }
            } finally {
                client.connectionPool.evictAll()
                client.dispatcher.executorService.shutdown()
            }
        }
    }

    @Test fun livePublicIndexAndGallery() {
        assumeTrue(System.getenv("KHITOMI_LIVE") == "1")
        runBlocking {
            val client = newHttpClient()
            try {
                val api = HitomiApi(client)
                val repo = OnlineRepository(api, folder.root)
                assertTrue(api.getGgjs().isNotBlank())
                val first = repo.latestPage(null, true)
                val second = repo.latestPage(checkNotNull(first.next), false)
                val ids = repo.koreanIds()
                val start = ids.indexOf(first.ids.first())
                assertTrue(start >= 0)
                assertArrayEquals(ids.copyOfRange(start, start + 400), first.ids + second.ids)
                val type = repo.tagIds("type:doujinshi").toSet()
                val id = ids.first { it in type }
                val info = repo.info(id)
                assertEquals("doujinshi", info.type)
                assertTrue(repo.withThumbnails(info).thumb1.startsWith("https://"))
                println("Korean=${ids.size} type=${type.size}")
                val summer = repo.searchIds(OnlineSearch(keywords = "여름"), false)
                val love = repo.searchIds(OnlineSearch(keywords = "LOVE"), false)
                println("summer=${summer.size} love=${love.size}")
                assertTrue(summer.size > 25 && love.size > 25)
                val korean = ids.toHashSet()
                assertTrue((summer + love).all { it in korean })
                assertTrue(love.take(10).any { !repo.info(it).title.contains("love", ignoreCase = true) })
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
                client.connectionPool.evictAll()
                client.dispatcher.executorService.shutdown()
            }
        }
    }
}
