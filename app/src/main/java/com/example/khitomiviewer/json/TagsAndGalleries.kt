package com.example.khitomiviewer.json

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
data class TagsAndGalleries(
  var galleries: List<GalleryBrief>,
  var tags: List<TagBrief>,
  var galleryRecords: List<GalleryRecordBrief>? = null
)

@Serializable
@Entity(tableName = "gallery_preference")
data class GalleryBrief(
  @PrimaryKey val gId: Long,
  /**
   * 0싫어요 1기본 2좋아요
   */
  val likeStatus: Int,
  val likeStatusChangedAt: Long = 0,
)

@Serializable
@Entity(tableName = "tag_preference")
data class TagBrief(
  @PrimaryKey val name: String,
  /**
   * 0싫어요 1기본 2좋아요
   */
  val likeStatus: Int,
  val likeStatusChangedAt: Long = 0,
)

@Serializable
@Entity(tableName = "reading_history")
data class GalleryRecordBrief(
  @PrimaryKey val gId: Long,
  val lastReadAt: Long,
  val lastReadPage: Int
)
