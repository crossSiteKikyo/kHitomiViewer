package com.example.khitomiviewer

import androidx.room.Room
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import java.io.File
import androidx.test.platform.app.InstrumentationRegistry
import com.example.khitomiviewer.json.*
import com.example.khitomiviewer.repository.BackupRepository
import com.example.khitomiviewer.repository.UserStore
import com.example.khitomiviewer.repository.LegacyCatalog
import com.example.khitomiviewer.repository.online.*
import com.example.khitomiviewer.viewmodel.ViewMangaViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import com.example.khitomiviewer.room.UserDatabase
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
    private val file = File(context.cacheDir, "legacy-test.db")
    private val catalog = LegacyCatalog(file)
    private val db = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java).build()
    private val users = UserStore(db, catalog)
    private val backup = BackupRepository(users)
    private val json = DataExportImportViewModel(backup).json
    private fun createLegacy() {
        SQLiteDatabase.openOrCreateDatabase(file, null).use { legacy ->
            legacy.execSQL("CREATE TABLE gallery(gId INTEGER, likeStatus INTEGER, likeStatusChangedAt INTEGER, lastReadAt INTEGER, lastReadPage INTEGER)")
            legacy.execSQL("INSERT INTO gallery VALUES (42, 2, 100, 200, 3)")
            legacy.execSQL("CREATE TABLE tag(name TEXT, likeStatus INTEGER, likeStatusChangedAt INTEGER)")
            legacy.execSQL("INSERT INTO tag VALUES ('artist:a', 0, 300), ('artist:a', 2, 100)")
        }
    }

    @After fun close() {
        db.close()
        SQLiteDatabase.deleteDatabase(file)
    }

    @Test fun migrateOnceAndRemoveCatalog() {
        createLegacy()
        users.prepare()
        assertFalse(file.exists())
        val original = users.export()
        assertEquals(listOf(GalleryBrief(42, 2, 100)), original.galleries)
        assertEquals(listOf(TagBrief("artist:a", 0, 300)), original.tags)
        assertEquals(listOf(GalleryRecordBrief(42, 200, 3)), original.galleryRecords)
        users.setGallery(42, 1, 0)
        users.setTag("artist:a", 2, 400)
        users.clearRecord(42)
        createLegacy()
        val reopened = UserStore(db, catalog)
        assertTrue(reopened.export().galleries.isEmpty())
        assertEquals(0, reopened.lastPage(42))
        assertEquals(2, reopened.export().tags.single().likeStatus)
        assertFalse(file.exists())
    }

    @Test fun freshInstallAndDictionary() {
        assertTrue(users.export().galleries.isEmpty())
        assertFalse(file.exists())
        val dictionary = TagDictionary.load(context.assets)
        assertEquals("full color", dictionary.search("풀 컬러", emptySet()).first().name)
        assertTrue(dictionary.search("안경", emptySet()).any { it.name == "female:glasses" })
        assertTrue(dictionary.search("오리지널", emptySet()).any { it.name == "parody:original" })
        assertTrue(dictionary.search("FULL COLOR", setOf("full color")).none { it.name == "full color" })
        assertTrue(dictionary.search("artist:", emptySet()).isNotEmpty())
        assertEquals(dictionary.search("artist:", emptySet()), dictionary.search("작가:", emptySet()))
    }

    @Test fun preHistoryDatabasePreservesPreferences() {
        SQLiteDatabase.openOrCreateDatabase(file, null).use { legacy ->
            legacy.execSQL("CREATE TABLE gallery(gId INTEGER, likeStatus INTEGER)")
            legacy.execSQL("CREATE TABLE tag(name TEXT, likeStatus INTEGER)")
            legacy.execSQL("INSERT INTO gallery VALUES (10, 0)")
            legacy.execSQL("INSERT INTO tag VALUES ('artist:test', 2)")
        }
        val saved = users.export()
        assertEquals(listOf(GalleryBrief(10, 0, 0)), saved.galleries)
        assertEquals(listOf(TagBrief("artist:test", 2, 0)), saved.tags)
        assertTrue(saved.galleryRecords.isNullOrEmpty())
    }

    @Test fun malformedCatalogStaysAvailableForRecovery() {
        SQLiteDatabase.openOrCreateDatabase(file, null).use { it.execSQL("CREATE TABLE unknown(id INTEGER)") }
        assertTrue(runCatching { users.prepare() }.isFailure)
        assertTrue(file.exists())
        assertFalse(db.users().migrated())
    }

    @Test fun pupilAndVioletImportWithoutCatalog() = runBlocking {
        val pupil = json.decodeFromString<PupilBackup>(
            """{"favorites":[41],"favorite_tags":[{"area":"series","tag":"example"}],"extra":0}"""
        )
        backup.importPupilBackupInfo(pupil)
        val file = File.createTempFile("violet", ".db", context.cacheDir)
        try {
            SQLiteDatabase.openOrCreateDatabase(file, null).use { violet ->
                violet.execSQL("CREATE TABLE BookmarkArticle(Article INTEGER, DateTime TEXT)")
                violet.execSQL("INSERT INTO BookmarkArticle VALUES (42, '2025-01-01 01:02:03.000000')")
                violet.execSQL("CREATE TABLE LOCAL_FAVORITES(GID INTEGER, TIME INTEGER)")
                violet.execSQL("INSERT INTO LOCAL_FAVORITES VALUES (43, 100)")
                violet.execSQL("CREATE TABLE BookmarkArtist(Artist TEXT, DateTime TEXT, IsGroup INTEGER)")
                violet.execSQL("INSERT INTO BookmarkArtist VALUES ('group1','2025-01-01 01:02:03.000000',1)")
                violet.execSQL("INSERT INTO BookmarkArtist VALUES ('artist1','2025-01-01 01:02:03.000000',0)")
                violet.execSQL("CREATE TABLE ArticleReadLog(Article INTEGER,DateTimeStart TEXT,LastPage INTEGER)")
                violet.execSQL("INSERT INTO ArticleReadLog VALUES (42,'2025-01-01 01:02:03.000000',7)")
            }
            val model = DataExportImportViewModel(backup)
            repeat(2) { model.importFromVioletDatabase(context, Uri.fromFile(file)).join() }
            val result = users.export()
            assertEquals(listOf(41L, 42L, 43L), result.galleries.map { it.gId })
            assertEquals(listOf("artist:artist1", "group:group1", "parody:example"), result.tags.map { it.name })
            assertEquals(7, users.lastPage(42))
            assertTrue(result.galleryRecords!!.single().lastReadAt > 0)
            assertEquals(result, json.decodeFromString<TagsAndGalleries>(json.encodeToString(result)))
        } finally {
            file.delete()
        }
        Unit
    }

    @Test fun relatedAndResumeUseUserDataWithoutCatalog() = runBlocking {
        val cache = File.createTempFile("library", ".tmp", context.cacheDir)
        cache.delete()
        cache.mkdir()
        try {
            val api = OnlineRepository(OnlineCache(cache)) { path ->
                when (path) {
                    "n/index-korean.nozomi" -> byteArrayOf(0, 0, 0, 42, 0, 0, 0, 43)
                    "galleries/42.js" -> """var galleryinfo = {"id":"42","title":"fixture","type":"manga","date":"test",
                        "files":[{"width":1,"height":1,"hash":"abc","name":"1"},{"width":1,"height":1,"hash":"def","name":"2"}]}""".toByteArray()
                    else -> throw OnlineHttpException(410)
                }
            }
            users.read(42, 7)
            users.setGallery(42, 2, 300L)
            users.setTag("artist:null", 0, 400L)
            val library = OnlineLibrary(api, users) { emptyList() }
            val rows = library.related(listOf(43, 41, 42, 42))
            assertEquals(listOf(43L, 42L), rows.map { it.state.gId })
            assertNotNull(rows.first().error)
            assertEquals(0, rows.last().row!!.tags.first().likeStatus)
            assertEquals(7, rows.last().row!!.lastReadPage)
            assertEquals(300L, library.galleries(Shelf.LIKED, "statusChangedAt", 1, 20)
                .first().first.items.single().likeStatusChangedAt)
            val viewer = ViewMangaViewModel(users, api, PreferenceManager(context))
            withContext(Dispatchers.Main) { viewer.setGalleryImages(42) }
            assertEquals(2, viewer.lastPage.intValue)
            viewer.updateLastPage(42, 1).join()
            assertEquals(1, users.lastPage(42))
            val before = users.export()
            withContext(Dispatchers.Main) { viewer.setGalleryImages(43) }
            assertNotNull(viewer.error)
            assertEquals(before, users.export())
        } finally {
            cache.listFiles()?.forEach { it.delete() }
            cache.delete()
        }
        Unit
    }

    @Test fun failedMigrationCanRetry() = runBlocking {
        createLegacy()
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail BEFORE INSERT ON reading_history BEGIN SELECT RAISE(ABORT, 'test'); END"
        )
        assertTrue(runCatching { users.prepare() }.isFailure)
        assertFalse(db.users().migrated())
        assertTrue(db.users().galleries().isEmpty())
        assertTrue(file.exists())
        assertEquals(42L, catalog.read().galleries.single().gId)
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
        assertEquals(restored, users.export())
        assertTrue(runCatching {
            users.merge(TagsAndGalleries(listOf(GalleryBrief(42, 2)), listOf(TagBrief("invalid", 9))))
        }.isFailure)
        assertEquals(restored, users.export())
    }

    @Test fun backupFilePreservesPublishedJsonKeysAndRejectsInvalidImport() = runBlocking {
        val expected = json.parseToJsonElement(
            """{
                "galleries":[{"gId":42,"likeStatus":2,"likeStatusChangedAt":1700000000001}],
                "tags":[{"name":"artist:테스트","likeStatus":0,"likeStatusChangedAt":1700000000002}],
                "galleryRecords":[{"gId":42,"lastReadAt":1700000000003,"lastReadPage":7}]
            }"""
        )
        val path = File.createTempFile("synthetic-backup", ".json", context.cacheDir)
        val uri = Uri.fromFile(path)
        suspend fun runOperation(action: (DataExportImportViewModel) -> Unit): String {
            val model = DataExportImportViewModel(backup)
            action(model)
            return withTimeout(10000) {
                while (model.statusString.value.isEmpty() || model.dbExportImportProgress.value) delay(10)
                model.statusString.value
            }
        }
        try {
            path.writeText(expected.toString())
            repeat(2) {
                assertTrue(runOperation { it.importFromJsonFileKHitomiViewer(context, uri) }.startsWith("불러오기 완료"))
            }
            val original = users.export()
            assertEquals(7, users.lastPage(42))
            path.writeText("{")
            assertTrue(runOperation { it.importFromJsonFileKHitomiViewer(context, uri) }.startsWith("불러오기 실패"))
            assertEquals(original, users.export())
            assertTrue(runOperation { it.backupDatabaseToUri(context, uri) }.startsWith("내보내기 완료"))
            assertEquals(expected, json.parseToJsonElement(path.readText()))
        } finally {
            path.delete()
        }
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
