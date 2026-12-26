package com.example.khitomiviewer.viewmodel

import android.app.Application
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.khitomiviewer.PreferenceManager
import com.example.khitomiviewer.repository.GithubRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppViewModel(
  application: Application,
  private val githubRepository: GithubRepository,
  private val prefManager: PreferenceManager
) : ViewModel() {
  private val context = application.applicationContext
  val currentVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName

  private val _uiEvent = MutableSharedFlow<UIEvent>()
  val uiEvent = _uiEvent.asSharedFlow()

  val onlineCursorEnabled = prefManager.onlineCursorEnabled
  val onlinePageSize = prefManager.onlinePageSize
  fun setOnlineCursorEnabled(enabled: Boolean) = viewModelScope.launch {
    prefManager.setOnlineCursorEnabled(enabled)
  }
  fun setOnlinePageSize(size: Int) = viewModelScope.launch {
    prefManager.setOnlinePageSize(size)
  }

  val pageSize = prefManager.pageSize
  fun setPageSize(size: Int) = viewModelScope.launch {
    prefManager.setPageSize(size)
  }

  val isAvifFormat = prefManager.isAvifFormat
  fun setAvifFormat(flag: Boolean) = viewModelScope.launch {
    prefManager.setAvifFormat(flag)
  }

  val galleryListUi = prefManager.galleryListUi
  fun setGalleryListUi(v: String) = viewModelScope.launch {
    prefManager.setGalleryListUi(v)
  }

  val galleryHideMode = prefManager.galleryHideMode
  fun setGalleryhideMode(v: String) = viewModelScope.launch {
    prefManager.setGalleryHideMode(v)
  }

  val galleryLikeStatusOrder = prefManager.galleryLikeStatusOrder
  fun setGalleryLikeStatusOrder(order: String) = viewModelScope.launch {
    prefManager.setGalleryLikeStatusOrder(order)
  }

  val tagLikeStatusOrder = prefManager.tagLikeStatusOrder
  fun setTagLikeStatusOrder(order: String) = viewModelScope.launch {
    prefManager.setTagLikeStatusOrder(order)
  }

  val isVolumeKeyPagingEnabled = prefManager.isVolumeKeyPaging
    .stateIn(viewModelScope, SharingStarted.Eagerly, false)

  fun toggleVolumeKeyPaging(enabled: Boolean) = viewModelScope.launch {
    prefManager.setVolumeKeyPaging(enabled)
  }

  val tagKorean = prefManager.tagKorean
  fun setTagKorean(enabled: Boolean) = viewModelScope.launch {
    prefManager.setTagKorean(enabled)
  }

  val galleryPreviewEnabled = prefManager.galleryPreviewEnabled
  fun setGalleryPreviewEnabled(enabled: Boolean) = viewModelScope.launch {
    prefManager.setGalleryPreviewEnabled(enabled)
  }

  val galleryStatusChangeEnabled = prefManager.galleryStatusChangeEnabled
  fun setGalleryStatusChangeEnabled(enabled: Boolean) = viewModelScope.launch {
    prefManager.setGalleryStatusChangeEnabled(enabled)
  }

  val galleryRelatedEnabled = prefManager.galleryRelatedEnabled
  fun setGalleryRelatedEnabled(enabled: Boolean) = viewModelScope.launch {
    prefManager.setGalleryRelatedEnabled(enabled)
  }

  var isPaginationActive = mutableStateOf(false)

  private val _volumeKeyEvent = MutableSharedFlow<VolumeKeyEvent>(extraBufferCapacity = 1)
  val volumeKeyEvent = _volumeKeyEvent.asSharedFlow()
  fun onVolumeKeyPressed(event: VolumeKeyEvent) {
    viewModelScope.launch { _volumeKeyEvent.emit(event) }
  }

  fun checkLatestVersion() =
    viewModelScope.launch(Dispatchers.IO) {
      try {
        val urlLink = "https://github.com/crossSiteKikyo/kHitomiViewer/releases/latest"

        val githubReleasesApi = githubRepository.getLatestRelease()
        val latest = githubReleasesApi.tag_name.removePrefix("v")
        if (!currentVersion.isNullOrBlank()) {
          if (isNewerVersion(latest, currentVersion))
            _uiEvent.emit(
              UIEvent.UpdateAvailable(
                version = latest,
                url = urlLink
              )
            )
          else {
            _uiEvent.emit(UIEvent.ShowToast("최신 버전입니다"))
          }
        }
      } catch (e: Exception) {
        Log.i("최신버전 체크 오류", "${e.message}")
        _uiEvent.emit(UIEvent.ShowToast("최신 버전 체크 오류: ${e.message}"))
      }
    }

  fun checkLatestVersionAtAppStart() =
    viewModelScope.launch(Dispatchers.IO) {
      try {
        val urlLink = "https://github.com/crossSiteKikyo/kHitomiViewer/releases/latest"

        val githubReleasesApi = githubRepository.getLatestRelease()
        val latest = githubReleasesApi.tag_name.removePrefix("v")
        if (!currentVersion.isNullOrBlank()) {
          if (isNewerVersion(latest, currentVersion))
            _uiEvent.emit(
              UIEvent.UpdateAvailable(
                version = latest,
                url = urlLink
              )
            )
        }
      } catch (e: Exception) {
        Log.i("최신버전 체크 오류", "${e.message}")
        _uiEvent.emit(UIEvent.ShowToast("최신 버전 체크 오류: ${e.message}"))
      }
    }

  fun isNewerVersion(latest: String, current: String): Boolean {
    val latestParts = latest.split(".").map { it.toInt() }
    val currentParts = current.split(".").map { it.toInt() }

    for (i in 0 until maxOf(latestParts.size, currentParts.size)) {
      val l = latestParts.getOrElse(i) { 0 }
      val c = currentParts.getOrElse(i) { 0 }
      if (l > c) return true
      if (l < c) return false
    }
    return false
  }

  val isDarkMode = prefManager.isDarkMode

  fun toggleDarkMode(isDark: Boolean) = viewModelScope.launch {
    prefManager.setDarkMode(!isDark)
  }
}

enum class VolumeKeyEvent { UP, DOWN }

sealed class UIEvent {
  data class UpdateAvailable(
    val version: String,
    val url: String
  ) : UIEvent()

  data class ShowToast(val message: String) : UIEvent()

  data class ShowSnackBar(
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
  ) : UIEvent()
}
