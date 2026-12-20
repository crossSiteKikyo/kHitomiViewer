package com.example.khitomiviewer.room.entity

data class Tag(
  val name: String,
  val koreanName: String? = null,
  /**
   * 0싫어요 1기본 2좋아요
   */
  val likeStatus: Int = 1,
  val likeStatusChangedAt: Long = 0L
)
