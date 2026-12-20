package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.room.GalleryState
import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.UnknownHostException

class OnlineLibraryTest {
    @get:Rule val folder = TemporaryFolder()
    private val rows = listOf(
        GalleryState(20, 2, 10, 2, 100),
        GalleryState(50, 0, 30, 6, 400),
        GalleryState(10, 2, 0, 0, 300),
        GalleryState(30, 1, 20, 3)
    )

    @Test fun sortAndPaginateBeforeNetwork() {
        val liked = rows.shelf(Shelf.LIKED, "statusChangedAt")
        assertEquals(listOf(10L, 20L), liked.map { it.gId })
        assertEquals(listOf(20L, 10L), rows.shelf(Shelf.LIKED, "gId").map { it.gId })
        assertEquals(listOf(50L), rows.shelf(Shelf.DISLIKED, "gId").map { it.gId })
        assertEquals(listOf(50L, 30L, 20L), rows.shelf(Shelf.HISTORY, "").map { it.gId })
        assertEquals(LibraryPage(listOf(rows.first()), 2, 2), liked.page(9, 1))
        assertEquals(1L, emptyList<Long>().page(1, 20).pages)
    }

    @Test fun offlineAndDeletedRetainIdentityAndHistory() = runBlocking {
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            if (path == "galleries/50.js") throw OnlineHttpException(410)
            throw UnknownHostException()
        }
        val deleted = repo.libraryItem(rows[1], emptyMap())
        val offline = repo.libraryItem(rows[0], emptyMap())
        assertEquals(rows[1], deleted.state)
        assertEquals(2, offline.state.lastReadPage)
        assertNotNull(deleted.error)
        assertNotNull(offline.error)
        assertNotEquals(deleted.error, offline.error)
    }

    @Test fun missingThumbnailStillAllowsOpeningAndCachedInfoWorksOffline() = runBlocking {
        val repo = OnlineRepository(OnlineCache(folder.root)) { path ->
            if (!path.endsWith(".js")) throw OnlineHttpException(404)
            """var galleryinfo = {"id":"20","title":"title","type":"manga","date":"test",
                "artists":[{"artist":"test","url":"a"}]}""".toByteArray()
        }
        val tag = Tag(name = "artist:test", likeStatus = 0)
        val row = repo.libraryItem(rows.first(), mapOf(tag.name to tag)).row!!
        assertEquals(0, row.tags.first().likeStatus)
        assertEquals(2, row.likeStatus)
        assertEquals("", row.thumb1)
        val offline = OnlineRepository(OnlineCache(folder.root)) { throw OnlineHttpException(404) }
        assertEquals(row.title, offline.libraryItem(rows.first(), emptyMap()).row?.title)
    }

    @Test fun cancellationIsNeverReportedAsMissing() = runBlocking {
        val repo = OnlineRepository(OnlineCache(folder.root)) { throw CancellationException() }
        assertTrue(runCatching { repo.libraryItem(rows.first(), emptyMap()) }.exceptionOrNull() is CancellationException)
    }
}
