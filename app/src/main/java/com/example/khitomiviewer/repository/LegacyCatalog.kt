package com.example.khitomiviewer.repository

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.example.khitomiviewer.json.GalleryBrief
import com.example.khitomiviewer.json.GalleryRecordBrief
import com.example.khitomiviewer.json.TagBrief
import com.example.khitomiviewer.json.TagsAndGalleries
import java.io.File

/** One-time upgrade from the original installed database. Never create or upgrade it. */
class LegacyCatalog(private val file: File) {
    fun read(): TagsAndGalleries {
        if (!file.exists()) return TagsAndGalleries(emptyList(), emptyList(), emptyList())
        // Android's default corruption handler deletes the database. Leave the original for recovery.
        return SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY) { _ -> }.use { db ->
            val gallery = db.columns("gallery")
            val tags = db.columns("tag")
            val galleryTime = if ("likeStatusChangedAt" in gallery) "likeStatusChangedAt" else "0"
            val tagTime = if ("likeStatusChangedAt" in tags) "likeStatusChangedAt" else "0"
            val states = db.rows("SELECT gId, likeStatus, $galleryTime FROM gallery WHERE likeStatus != 1 ORDER BY gId") {
                GalleryBrief(getLong(0), getInt(1), getLong(2))
            }
            val preferences = db.rows("SELECT name, likeStatus, $tagTime FROM tag WHERE likeStatus != 1") {
                TagBrief(getString(0).trim(), getInt(1), getLong(2))
            }.sortedByDescending { it.likeStatusChangedAt }.distinctBy { it.name }.sortedBy { it.name }
            val history = if ("lastReadAt" in gallery) {
                db.rows("SELECT gId, lastReadAt, lastReadPage FROM gallery WHERE lastReadAt != 0 OR lastReadPage != 0 ORDER BY gId") {
                    GalleryRecordBrief(getLong(0), getLong(1), getInt(2))
                }
            } else emptyList()
            TagsAndGalleries(states, preferences, history).validated()
        }
    }

    fun removeAfterMigration() {
        if (file.isFile) SQLiteDatabase.deleteDatabase(file)
    }

    private fun SQLiteDatabase.columns(table: String) = rows("PRAGMA table_info($table)") { getString(1) }

    private fun <T> SQLiteDatabase.rows(sql: String, read: Cursor.() -> T): List<T> =
        rawQuery(sql, null).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.read()) } }
}
