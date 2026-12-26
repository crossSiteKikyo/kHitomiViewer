package com.example.khitomiviewer.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.khitomiviewer.PreferenceManager
import com.example.khitomiviewer.MangaViewMode
import com.example.khitomiviewer.repository.UserStore
import com.example.khitomiviewer.repository.online.OnlineRepository
import com.example.khitomiviewer.repository.online.lookupMessage
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ViewMangaViewModel(
    private val users: UserStore,
    private val online: OnlineRepository,
    private val prefManager: PreferenceManager
) : ViewModel() {

    private val writes = Mutex()
    var pages by mutableStateOf<List<GalleryPreviewFile>>(emptyList())
        private set
    var imagesLoading = mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    val title = mutableStateOf("제목")

    val lastPage = mutableIntStateOf(1)

    val mangaViewMode = prefManager.mangaViewMode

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
        pages = emptyList()
        try {
            require(gId in 1..Int.MAX_VALUE.toLong())
            val info = online.info(gId.toInt())
            val files = info.files.map {
                require(it.hash.length >= 3 && it.hash.takeLast(3).toIntOrNull(16) != null)
                GalleryPreviewFile(it.hash, it.hasavif == 1, it.width, it.height)
            }
            if (files.isNotEmpty()) {
                lastPage.intValue = writes.withLock {
                    withContext(Dispatchers.IO) {
                        users.read(gId)
                        users.lastPage(gId).coerceIn(1, files.size)
                    }
                }
            }
            title.value = info.title
            pages = files
        } catch (e: Exception) {
            error = e.lookupMessage()
        }
        imagesLoading.value = false
    }

    fun selectViewMode(gId: Long, current: MangaViewMode, next: MangaViewMode) = viewModelScope.launch {
        if (current.method != next.method) {
            val page = writes.withLock { withContext(Dispatchers.IO) { users.lastPage(gId) } }
            lastPage.intValue = page.coerceIn(1, pages.size.coerceAtLeast(1))
        }
        prefManager.setMangaViewMode(next)
    }

    fun updateLastPage(gId: Long, page: Int) = viewModelScope.launch {
        writes.withLock { withContext(Dispatchers.IO) { users.read(gId, page) } }
    }
}
