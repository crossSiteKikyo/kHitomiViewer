package com.example.khitomiviewer.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.khitomiviewer.PreferenceManager
import com.example.khitomiviewer.repository.GalleryRepository
import com.example.khitomiviewer.repository.online.OnlineRepository
import com.example.khitomiviewer.repository.online.lookupMessage
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ViewMangaViewModel(
    private val galleryRepository: GalleryRepository,
    private val online: OnlineRepository,
    private val prefManager: PreferenceManager
) : ViewModel() {

    private val writes = Mutex()
    var imageHashes = mutableStateListOf<String>()
    var imagesLoading = mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    val title = mutableStateOf("제목")

    val lastPage = mutableIntStateOf(1)

    val isRtlMode = prefManager.isRtlMode
    fun toggleRtlMode(isRtl: Boolean) = viewModelScope.launch {
        prefManager.setRtl(!isRtl)
    }

    val viewMethod = prefManager.viewMethod
    fun setViewMethod(method: String) = viewModelScope.launch {
        prefManager.setViewMethod(method)
    }

    val isAutoPlayLoop = prefManager.isAutoPlayLoop
    fun toggleIsAutoPlayLoop(isAutoPlayLoop: Boolean) = viewModelScope.launch {
        prefManager.setAutoPlayLoop(isAutoPlayLoop)
    }

    val autoPlayPeriod = prefManager.autoPlayPeriod
    fun updateAutoPlayPeriod(period: Int) = viewModelScope.launch {
        prefManager.updateAutoPlayPeriod(period)
    }

    val tempIsLoop = mutableStateOf(false)
    val tempPeriod = mutableStateOf("")
    val isAutoPlaying = mutableStateOf(false)

    suspend fun setGalleryImages(gId: Long) {
        imagesLoading.value = true
        error = null
        imageHashes.clear()
        try {
            require(gId in 1..Int.MAX_VALUE.toLong())
            val info = online.info(gId.toInt())
            val hashes = info.files.map { it.hash }
            if (hashes.isNotEmpty()) {
                require(hashes.all { it.length >= 3 && it.takeLast(3).toIntOrNull(16) != null })
                lastPage.intValue = writes.withLock {
                    withContext(Dispatchers.IO) {
                        galleryRepository.updateLastReadAt(gId)
                        galleryRepository.lastReadPage(gId).coerceIn(1, hashes.size)
                    }
                }
            }
            title.value = info.title
            imageHashes.addAll(hashes)
        } catch (e: Exception) {
            error = e.lookupMessage()
        }
        imagesLoading.value = false
    }

    fun reloadLastPage(gId: Long) = viewModelScope.launch {
        val page = writes.withLock { withContext(Dispatchers.IO) { galleryRepository.lastReadPage(gId) } }
        lastPage.intValue = page.coerceIn(1, imageHashes.size.coerceAtLeast(1))
    }

    fun updateLastPage(gId: Long, page: Int) = viewModelScope.launch {
        writes.withLock { withContext(Dispatchers.IO) { galleryRepository.updateLastReadPage(gId, page) } }
    }
}
