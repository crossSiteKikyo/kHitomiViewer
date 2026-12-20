package com.example.khitomiviewer

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.khitomiviewer.json.*
import com.example.khitomiviewer.repository.BackupRepository
import com.example.khitomiviewer.repository.UserStore
import com.example.khitomiviewer.room.KHitomiDatabase
import com.example.khitomiviewer.room.UserDatabase
import com.example.khitomiviewer.room.entity.Gallery
import com.example.khitomiviewer.room.entity.Tag
import com.example.khitomiviewer.viewmodel.DataExportImportViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class UserStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val catalog = Room.inMemoryDatabaseBuilder(context, KHitomiDatabase::class.java).build()
    private val db = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java).build()
    private val users = UserStore(db, catalog)
    private val backup = BackupRepository(users) {}
    private val json = DataExportImportViewModel(backup).json
    private val item = Gallery(42, "Title", "", "", "", 1, 2, 100, 1, 200, 3)

    @After fun close() {
        db.close()
        catalog.close()
    }

    @Test fun migrateOnceAndRecoverCatalog() = runBlocking {
        catalog.galleryDao().insert(item)
        catalog.tagDao().insert(Tag(name = "artist:a", likeStatus = 0, likeStatusChangedAt = 300))
        users.prepare()
        val original = users.export()
        assertEquals(listOf(GalleryBrief(42, 2, 100)), original.galleries)
        assertEquals(listOf(TagBrief("artist:a", 0, 300)), original.tags)
        assertEquals(listOf(GalleryRecordBrief(42, 200, 3)), original.galleryRecords)
        users.setGallery(42, 1, 0)
        users.setTag("artist:a", 2, 400)
        users.clearRecord(42)
        catalog.galleryDao().updateGalleryLike(42, 2, 100)
        catalog.galleryDao().updateRecord(42, 200, 3)
        catalog.tagDao().updateTagLikeByName("artist:a", 0, 300)
        val reopened = UserStore(db, catalog)
        reopened.reconcile()
        assertTrue(reopened.export().galleries.isEmpty())
        assertEquals(0, reopened.lastPage(42))
        assertEquals(1, catalog.galleryDao().findById(42).likeStatus)
        assertEquals(0L, catalog.galleryDao().findById(42).lastReadAt)
        assertEquals(2, catalog.tagDao().findByName("artist:a").likeStatus)
    }

    @Test fun failedMigrationCanRetry() = runBlocking {
        catalog.galleryDao().insert(item)
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail BEFORE INSERT ON reading_history BEGIN SELECT RAISE(ABORT, 'test'); END"
        )
        assertTrue(runCatching { users.prepare() }.isFailure)
        assertFalse(db.users().migrated())
        assertTrue(db.users().galleries().isEmpty())
        assertEquals(item, catalog.galleryDao().findById(42))
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail")
        users.prepare()
        assertEquals(3, users.lastPage(42))
    }

    @Test fun olderJsonMergesAndSurvivesDeletion() = runBlocking {
        users.read(42)
        users.read(42, 7)
        val data = json.decodeFromString<TagsAndGalleries>(
            """{"galleries":[{"gId":42,"likeStatus":0}],"tags":[{"name":"artist:a","likeStatus":2}],"extra":0}"""
        )
        backup.updateLikeDislikeInfo(data)
        val restored = users.export()
        assertEquals(7, users.lastPage(42))
        assertEquals(0, users.galleryStates.first().single().likeStatus)
        assertEquals("artist:a", users.tagStates.first().single().name)
        assertEquals(0L, restored.tags.single().likeStatusChangedAt)
        catalog.galleryDao().insert(item.copy(likeStatus = 1))
        catalog.tagDao().insert(Tag(name = "artist:a"))
        users.onGalleryAdded(42)
        users.onTagAdded("artist:a")
        assertEquals(0, catalog.galleryDao().findById(42).likeStatus)
        assertEquals(7, catalog.galleryDao().findById(42).lastReadPage)
        assertEquals(2, catalog.tagDao().findByName("artist:a").likeStatus)
        catalog.galleryDao().delete(item)
        assertEquals(restored, users.export())
        assertTrue(runCatching {
            users.merge(TagsAndGalleries(listOf(GalleryBrief(42, 2)), listOf(TagBrief("invalid", 9))))
        }.isFailure)
        assertEquals(restored, users.export())
    }

    @OptIn(ExperimentalSerializationApi::class)
    @Test fun optionalPrivateBackupRoundTrip() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("backup") == "true")
        val file = context.cacheDir.resolve("roundtrip.json")
        try {
            val original = file.inputStream().use { json.decodeFromStream<TagsAndGalleries>(it) }
            repeat(2) { backup.updateLikeDislikeInfo(original) }
            val exported = ByteArrayOutputStream()
            json.encodeToStream(backup.exportTagsAndGalleries(), exported)
            val restored = json.decodeFromStream<TagsAndGalleries>(exported.toByteArray().inputStream())
            // Avoid including any identifying data in assertion reports.
            assertTrue(original.galleries.sortedBy { it.gId } == restored.galleries)
            assertTrue(original.tags.sortedBy { it.name } == restored.tags)
            assertTrue(original.galleryRecords.orEmpty().sortedBy { it.gId } == restored.galleryRecords)
            println("Verified ${restored.galleries.size} galleries, ${restored.tags.size} tags, ${restored.galleryRecords.orEmpty().size} records")
        } finally {
            file.delete()
        }
    }
}
