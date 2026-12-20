package com.example.khitomiviewer.room

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.example.khitomiviewer.json.GalleryBrief
import com.example.khitomiviewer.json.GalleryRecordBrief
import com.example.khitomiviewer.json.TagBrief
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "migration_marker")
data class MigrationMarker(@PrimaryKey val version: Int = 1)

data class GalleryState(val gId: Long, val likeStatus: Int, val lastReadAt: Long, val lastReadPage: Int,
                        val likeStatusChangedAt: Long = 0)

@Dao
interface UserDao {
    @Query("SELECT EXISTS(SELECT 1 FROM migration_marker WHERE version = 1)")
    fun migrated(): Boolean

    @Insert
    fun markMigrated(marker: MigrationMarker)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putGalleries(values: List<GalleryBrief>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putTags(values: List<TagBrief>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putHistory(values: List<GalleryRecordBrief>)

    @Query("DELETE FROM gallery_preference WHERE likeStatus = 1")
    fun removeNeutralGalleries()

    @Query("DELETE FROM tag_preference WHERE likeStatus = 1")
    fun removeNeutralTags()

    @Query("DELETE FROM reading_history WHERE gId = :id")
    fun clearHistory(id: Long)

    @Query("SELECT * FROM gallery_preference ORDER BY gId")
    fun galleries(): List<GalleryBrief>

    @Query("SELECT * FROM tag_preference ORDER BY name")
    fun tags(): List<TagBrief>

    @Query("SELECT * FROM reading_history ORDER BY gId")
    fun history(): List<GalleryRecordBrief>

    @Query("SELECT * FROM reading_history WHERE gId = :id")
    fun record(id: Long): GalleryRecordBrief?

    @Query("SELECT * FROM gallery_preference WHERE gId = :id")
    fun gallery(id: Long): GalleryBrief?

    @Query("SELECT * FROM tag_preference WHERE name = :name")
    fun tag(name: String): TagBrief?

    @Query("SELECT * FROM tag_preference ORDER BY name")
    fun observeTags(): Flow<List<TagBrief>>

    @Query("""
        SELECT p.gId, p.likeStatus, IFNULL(h.lastReadAt, 0) AS lastReadAt,
               IFNULL(h.lastReadPage, 0) AS lastReadPage, p.likeStatusChangedAt
        FROM gallery_preference p LEFT JOIN reading_history h ON h.gId = p.gId
        UNION ALL
        SELECT h.gId, 1, h.lastReadAt, h.lastReadPage, 0 FROM reading_history h
        WHERE NOT EXISTS (SELECT 1 FROM gallery_preference p WHERE p.gId = h.gId)
    """)
    fun observeGalleries(): Flow<List<GalleryState>>
}

// No foreign keys into the replaceable gallery catalog.
@Database(
    entities = [GalleryBrief::class, TagBrief::class, GalleryRecordBrief::class, MigrationMarker::class],
    version = 1
)
abstract class UserDatabase : RoomDatabase() {
    abstract fun users(): UserDao
}
