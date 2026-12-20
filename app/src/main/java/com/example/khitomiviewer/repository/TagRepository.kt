package com.example.khitomiviewer.repository

import com.example.khitomiviewer.room.KHitomiDatabase
import com.example.khitomiviewer.room.entity.Tag

class TagRepository(private val db: KHitomiDatabase, private val users: UserStore) {
    private val tagDao = db.tagDao()

    fun findByIds(tagIdList: List<Long>): List<Tag> = tagDao.findByIds(tagIdList)

    fun findByKeyword(keyword: String, excludedTagIds: List<Long>, limit: Int): List<Tag> {
        return tagDao.findByKeyword("%${keyword}%", excludedTagIds, limit)
    }

    fun updateTagLike(name: String, likeStatus: Int, likeStatusChangedAt: Long) =
        users.setTag(name, likeStatus, likeStatusChangedAt)

    fun applyKoreanNames(translationMap: Map<String, String>): Int {
        val targetTags = tagDao.getTagsWithNoKoreanName()
        val updatedTags = targetTags.mapNotNull { tag ->
            val translated = translationMap[tag.name]
            if (translated != null) tag.copy(koreanName = translated)
            else null
        }
        if (updatedTags.isNotEmpty()) {
            db.runInTransaction {
                updatedTags.forEach { tagDao.translate(it.tagId, requireNotNull(it.koreanName)) }
            }
        }
        return updatedTags.size
    }
}
