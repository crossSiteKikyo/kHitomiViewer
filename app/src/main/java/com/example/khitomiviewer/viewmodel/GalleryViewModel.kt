package com.example.khitomiviewer.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.khitomiviewer.PreferenceManager
import com.example.khitomiviewer.repository.UserStore
import com.example.khitomiviewer.repository.online.OnlineLibrary
import com.example.khitomiviewer.repository.online.lookupMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LikedGalleryImportResult(
  val saved: Boolean,
  val message: String
)

class GalleryViewModel(
  private val users: UserStore,
  private val prefManager: PreferenceManager,
  val library: OnlineLibrary
) : ViewModel() {

  val pageSize =
    prefManager.pageSize.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = 20
    )

  var maxPage by mutableLongStateOf(1)


  var showTypeIdList: StateFlow<List<Long>> = prefManager.typeIdList.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = listOf(1L, 2L, 3L, 4L, 5L)
  )

  fun resetGalleryRecord(gId: Long, onSaved: () -> Unit) = viewModelScope.launch(Dispatchers.IO) {
    users.clearRecord(gId)
    onSaved()
  }

  suspend fun importMissingGalleryAsLiked(gId: Long): LikedGalleryImportResult {
    if (gId <= 0L || gId > Int.MAX_VALUE) {
      return LikedGalleryImportResult(false, "숫자 gid를 입력하세요.")
    }
    return withContext(Dispatchers.IO) {
      try {
        val info = library.online.info(gId.toInt())
        users.setGallery(gId, 2, System.currentTimeMillis())
        LikedGalleryImportResult(true, "좋아요로 저장했습니다.\n${info.title}")
      } catch (e: Exception) {
        LikedGalleryImportResult(
          false,
          e.lookupMessage()
        )
      }
    }
  }

  fun clearPreference(id: Long) = viewModelScope.launch(Dispatchers.IO) {
    users.setGallery(id, 1, 0L)
  }

  fun typeOnOff(typeId: Long, flag: Boolean) = viewModelScope.launch {
    if (flag) {
      if (typeId !in showTypeIdList.value) {
        val newList = showTypeIdList.value.toMutableList()
        newList.add(typeId)
        prefManager.setTypeIdList(newList)
      }
    } else {
      if (typeId in showTypeIdList.value) {
        val newList = showTypeIdList.value.toMutableList()
        newList.remove(typeId)
        prefManager.setTypeIdList(newList)
      }
    }
  }

}
