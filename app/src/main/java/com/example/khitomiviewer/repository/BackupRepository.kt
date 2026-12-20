package com.example.khitomiviewer.repository

import com.example.khitomiviewer.json.GalleryBrief
import com.example.khitomiviewer.json.GalleryRecordBrief
import com.example.khitomiviewer.json.PupilBackup
import com.example.khitomiviewer.json.TagBrief
import com.example.khitomiviewer.json.TagsAndGalleries

class BackupRepository(
    private val users: UserStore,
    private val onChanged: () -> Unit
) {
    fun exportTagsAndGalleries(): TagsAndGalleries = users.export()

    fun updateLikeDislikeInfo(data: TagsAndGalleries) {
        users.merge(data)
        onChanged()
    }

    fun importPupilBackupInfo(pupilBackup: PupilBackup) {
        val tags = pupilBackup.favorite_tags.map { t ->
            val name = when (t.area) {
                "artist", "group", "character", "female", "male" -> "${t.area}:${t.tag}"
                "series" -> "parody:${t.tag}"
                else -> t.tag
            }
            TagBrief(name, 2)
        }
        updateLikeDislikeInfo(TagsAndGalleries(pupilBackup.favorites.map { GalleryBrief(it, 2) }, tags))
    }

    fun importVioletBookmarks(
        galleryBookmarkInfos: List<GalleryBookmarkInfo>,
        tagBookmarkInfos: List<TagBookmarkInfo>,
        articleReadLogs: List<ArticleReadLog>
    ) {
        updateLikeDislikeInfo(TagsAndGalleries(
            galleryBookmarkInfos.map { GalleryBrief(it.gId, 2, it.time) },
            tagBookmarkInfos.map { TagBrief(it.name, 2, it.time) },
            articleReadLogs.map { GalleryRecordBrief(it.gId, it.lastReadAt, it.lastReadPage) }
        ))
    }
}

data class GalleryBookmarkInfo(
    val gId: Long,
    val time: Long
)

data class TagBookmarkInfo(
    val name: String,
    val time: Long
)

data class ArticleReadLog(
    val gId: Long,
    val lastReadAt: Long,
    val lastReadPage: Int
)
