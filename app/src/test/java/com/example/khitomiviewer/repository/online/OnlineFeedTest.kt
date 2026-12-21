package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.room.GalleryState
import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Collections
import java.nio.ByteBuffer

class OnlineFeedTest {
    @get:Rule val folder = TemporaryFolder()
    private val calls = Collections.synchronizedList(mutableListOf<String>())
    private val prefs = FeedPreferences(
        mapOf(9L to GalleryState(9, 0, 0, 0), 8L to GalleryState(8, 2, 100, 3)),
        mapOf("artist:blocked" to Tag(name = "artist:blocked", likeStatus = 0)),
        mapOf("manga" to 1L)
    )

    private fun repo() = OnlineRepository(OnlineCache(folder.root)) { path ->
        calls.add(path)
        val id = path.substringAfter('/').substringBefore('.').toInt()
        if (id == 8) delay(60)
        if (id == 4) throw OnlineHttpException(404)
        if (id == 3) throw OnlineHttpException(429)
        val type = if (id == 6) "gamecg" else "manga"
        val artist = if (id == 7) "blocked" else "a"
        if (path.endsWith(".js")) {
            """var galleryinfo = {"id":"$id","title":"t","type":"$type","date":"test",
                "files":[{"name":"1.jpg","width":1,"height":1,"hash":"${"a".repeat(64)}"}],
                "artists":[{"artist":"$artist","url":"a"}]}""".toByteArray()
        } else {
            """<div class="dj-img-cont"><picture><img data-src="//example.org/$id"></picture></div>""".toByteArray()
        }
    }

    @Test fun filtersPreserveOrderAndSkipDeletedWithoutHtml() = runBlocking {
        val rows = fetchRows(repo(), intArrayOf(9, 8, 7, 6, 5, 4), prefs, false)
        assertEquals(listOf(8L, 5L), rows.map { it.gId })
        assertFalse("galleries/9.js" in calls)
        assertTrue(calls.none { it.endsWith(".html") })
        assertEquals(rows.first().thumb1, rows.first().thumb2)
        assertEquals(1f, rows.first().thumb1Ratio, 0f)
        assertEquals(1f, rows.first().thumb2Ratio, 0f)
        assertEquals(3, rows.first().lastReadPage)
        assertEquals(2, rows.first().likeStatus)
        val blocked = prefs.copy(tags = mapOf("artist:a" to Tag(name = "artist:a", likeStatus = 0)))
        assertNull(blocked.applyTo(rows.first()))
    }

    @Test fun intersectBeforeDetailsAndSkipSyntheticIndexes() = runBlocking {
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            calls.add(path)
            val ids = when (path) {
                tagPath("artist:a") -> listOf(9, 8, 7, 5, 5)
                tagPath("full color") -> listOf(5, 8, 6, 5)
                tagPath("parody:b") -> listOf(6, 7)
                else -> error(path)
            }
            ByteBuffer.allocate(ids.size * 4).apply { ids.forEach { putInt(it) } }.array()
        }
        val tags = listOf("artist:a", "full color", "artist:a", "group:null").map { Tag(name = it) }
        assertArrayEquals(intArrayOf(8, 5), repo.searchIds(OnlineSearch(tags), false))
        assertEquals(2, calls.size)
        assertTrue(repo.searchIds(OnlineSearch(tags + Tag(name = "parody:b")), false).isEmpty())
    }

    @Test fun keywordMatchesOutsideTitleStillRequireAllTags() = runBlocking {
        val repo = repo()
        val tags = listOf(Tag(name = "artist:a"), Tag(name = "group:null"))
        val ids = intArrayOf(9, 8, 7, 6, 5)
        assertTrue(fetchRows(repo, ids, prefs, false, OnlineSearch(tags + Tag(name = "extra"))).isEmpty())
        assertTrue(calls.none { it.endsWith(".html") })
        val rows = fetchRows(repo, ids, prefs, false, OnlineSearch(tags, "other"))
        assertEquals(listOf(8L, 5L), rows.map { it.gId })
    }

    @Test fun cancellingSearchStopsBothIndexRequests() = runBlocking {
        val started = Channel<String>(2)
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            started.send(path)
            try {
                awaitCancellation()
            } finally {
                calls.add(path)
            }
        }
        val search = OnlineSearch(listOf(Tag(name = "first"), Tag(name = "second")))
        val job = launch { repo.searchIds(search, false) }
        withTimeout(5000) {
            repeat(2) { started.receive() }
            job.cancelAndJoin()
        }
        assertEquals(search.names.map(::tagPath).toSet(), calls.toSet())
    }

    @Test fun subscriptionsKeepDislikesAndIgnoreTypeSettingsButRequireLikedTag() = runBlocking {
        val user = prefs.copy(
            types = emptyMap(),
            tags = prefs.tags + ("group:null" to Tag(name = "group:null", likeStatus = 2))
        )
        val subscribed = user.forMode(FeedMode.SUBSCRIPTIONS)
        val rows = fetchRows(repo(), intArrayOf(9, 8, 7), subscribed, false)
        assertEquals(listOf(9L, 8L, 7L), rows.mapNotNull(subscribed::applyTo).map { it.gId })
        assertEquals(0, rows.first().likeStatus)
        assertNull(prefs.forMode(FeedMode.SUBSCRIPTIONS).applyTo(rows.first()))
        assertNull(prefs.forMode(FeedMode.RANKING).applyTo(rows.last()))
    }

    @Test fun rateLimitDoesNotBecomeEmptyResult() = runBlocking {
        val failure = runCatching { fetchRows(repo(), intArrayOf(3), prefs, false) }.exceptionOrNull()
        assertEquals(429, (failure as OnlineHttpException).status)
        assertEquals(1, calls.size)
    }
}
