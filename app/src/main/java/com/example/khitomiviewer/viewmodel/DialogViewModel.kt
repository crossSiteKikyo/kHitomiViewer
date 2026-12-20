package com.example.khitomiviewer.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.khitomiviewer.repository.GalleryRepository
import com.example.khitomiviewer.repository.online.OnlineLibrary
import com.example.khitomiviewer.repository.online.lookupMessage
import kotlinx.coroutines.Job
import com.example.khitomiviewer.repository.TagRepository
import com.example.khitomiviewer.room.GalleryFullDto
import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

data class GalleryPreviewFile(
    val hash: String,
    val hasAvif: Boolean,
    val width: Int,
    val height: Int
)

class DialogViewModel(
    private val galleryRepository: GalleryRepository,
    private val tagRepository: TagRepository,
    private val library: OnlineLibrary
) : ViewModel() {

    var selectedTag by mutableStateOf<Tag?>(null)
    var selectedGallery by mutableStateOf<GalleryFullDto?>(null)
    var previewFiles by mutableStateOf<List<GalleryPreviewFile>>(emptyList())
    var previewLoading by mutableStateOf(false)
    var previewError by mutableStateOf<String?>(null)
    var relatedGalleries by mutableStateOf<List<GalleryFullDto>>(emptyList())
    var relatedLoading by mutableStateOf(false)
    var relatedError by mutableStateOf<String?>(null)
    private var previewRequest: Job? = null

    val selectedGalleryDetail = mutableStateOf<GalleryFullDto?>(null)

    fun setGalleryDetail(galleryFullDto: GalleryFullDto) {
        selectedGalleryDetail.value = galleryFullDto
    }

    fun galleryDetailReloading() = viewModelScope.launch(Dispatchers.IO) {
        val detail = selectedGalleryDetail.value ?: return@launch
        val updated = galleryRepository.withUserState(detail)
        if (selectedGalleryDetail.value === detail) selectedGalleryDetail.value = updated
    }

    fun setTag(tag: Tag) {
        selectedTag = tag
    }

    fun setGallery(row: GalleryFullDto, resetPreviewImmediately: Boolean = true) {
        val gId = row.gId
        previewRequest?.cancel()
        selectedGallery = row
        if (resetPreviewImmediately) previewFiles = emptyList()
        relatedGalleries = emptyList()
        relatedError = null
        previewError = null
        previewLoading = true
        previewRequest = viewModelScope.launch {
            try {
                val info = library.online.info(gId.toInt())
                previewFiles = info.files.filter { it.hash.length >= 3 }
                    .map { GalleryPreviewFile(it.hash, it.hasavif == 1, it.width, it.height) }
            } catch (e: Exception) {
                previewError = e.lookupMessage()
                previewFiles = emptyList()
            }
            previewLoading = false
        }
    }

    suspend fun loadRelated(id: Long) {
        relatedLoading = true
        relatedError = null
        try {
            val info = library.online.info(id.toInt())
            val items = library.related(info.related.filterNot { it == id })
            relatedGalleries = items.mapNotNull { it.row }
            val failed = items.size - relatedGalleries.size
            if (failed > 0) relatedError = "관련 갤러리 ${failed}개를 불러오지 못했습니다."
        } catch (e: Exception) {
            relatedError = e.lookupMessage()
        } finally {
            relatedLoading = false
        }
    }

    fun changeTagLike(like: Int, onSaved: () -> Unit) {
        val tag = selectedTag ?: return
        viewModelScope.launch(Dispatchers.IO) {
            tagRepository.updateTagLike(tag.name, like, if (like == 1) 0L else System.currentTimeMillis())
            galleryRepository.clearMatchSetCache()
            galleryDetailReloading()
            withContext(Dispatchers.Main) { onSaved() }
        }
    }

    fun changeGalleryLike(like: Int, onSaved: () -> Unit) {
        val gId = selectedGallery?.gId ?: return
        viewModelScope.launch(Dispatchers.IO) {
            galleryRepository.updateGalleryLike(gId, like, if (like == 1) 0L else System.currentTimeMillis())
            galleryDetailReloading()
            withContext(Dispatchers.Main) { onSaved() }
        }
    }
}
