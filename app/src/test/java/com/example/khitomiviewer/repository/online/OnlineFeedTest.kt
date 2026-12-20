package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.room.dao.GalleryState
import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Collections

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
                "artists":[{"artist":"$artist","url":"a"}]}""".toByteArray()
        } else {
            """<div class="dj-img-cont"><picture><img data-src="//example.org/$id"></picture></div>""".toByteArray()
        }
    }

    @Test fun filtersBeforeHtmlPreservesOrderAndSkipsDeleted() = runBlocking {
        val rows = fetchRows(repo(), intArrayOf(9, 8, 7, 6, 5, 4), prefs, false)
        assertEquals(listOf(8L, 5L), rows.map { it.gId })
        assertFalse("galleries/9.js" in calls)
        assertEquals(setOf("galleryblock/8.html", "galleryblock/5.html"), calls.filter { it.endsWith(".html") }.toSet())
        assertEquals(3, rows.first().lastReadPage)
        assertEquals(2, rows.first().likeStatus)
        val blocked = prefs.copy(tags = mapOf("artist:a" to Tag(name = "artist:a", likeStatus = 0)))
        assertNull(blocked.applyTo(rows.first()))
    }

    @Test fun rateLimitDoesNotBecomeEmptyResult() = runBlocking {
        val failure = runCatching { fetchRows(repo(), intArrayOf(3), prefs, false) }.exceptionOrNull()
        assertEquals(429, (failure as OnlineHttpException).status)
        assertEquals(1, calls.size)
    }
}
