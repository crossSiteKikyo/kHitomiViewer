package com.example.khitomiviewer

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.khitomiviewer.repository.online.onlineTypes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import okio.IOException

// 전역 인스턴스 생성
val Context.dataStore by preferencesDataStore(name = "setting")

internal const val DEFAULT_ONLINE_PAGE_SIZE = 50
internal val onlinePageSizes = listOf(25, DEFAULT_ONLINE_PAGE_SIZE, 100)

internal fun enabledTypeIds(saved: String?): List<Long> {
  val all = onlineTypes.values.toList()
  if (saved == null) return all
  val ids = try {
    Json.decodeFromString<List<Long>>(saved)
  } catch (_: IllegalArgumentException) {
    return all
  }
  return all.filter { it in ids }.ifEmpty { all }
}

internal fun updatedTypeIds(current: List<Long>, id: Long, enabled: Boolean): List<Long>? =
  when {
    enabled == (id in current) -> current
    enabled -> current + id
    current.size == 1 -> null
    else -> current - id
  }

enum class MangaViewMode(val method: String, val rtl: Boolean? = null) {
  SCROLL("scroll"),
  LEFT_TO_RIGHT("swipe", false),
  RIGHT_TO_LEFT("swipe", true),
  VERTICAL("swipeVertical");

  companion object {
    fun fromSettings(method: String, rtl: Boolean) = when (method) {
      "scroll" -> SCROLL
      "swipe" -> if (rtl) RIGHT_TO_LEFT else LEFT_TO_RIGHT
      else -> VERTICAL
    }
  }
}

class PreferenceManager(private val context: Context) {
  // 키들 정의
  private object Keys {
    val IS_DARK_MODE = booleanPreferencesKey("is_dark_mode")
    val IS_RTL_MODE = booleanPreferencesKey("is_rtl")
    val IS_AVIF_FORMAT = booleanPreferencesKey("is_avif_format")
    val IS_AUTO_PLAY_LOOP = booleanPreferencesKey("is_auto_play_loop")
    val AUTO_PLAY_PERIOD = intPreferencesKey("auto_play_period")
    val AUTO_PLAY_TENTHS = intPreferencesKey("auto_play_period_tenths")
    val TYPE_ID_LIST = stringPreferencesKey("showTypeIdList")
    val IS_VOLUME_KEY_PAGING = booleanPreferencesKey("is_volume_key_paging")
    val TAG_KOREAN = booleanPreferencesKey("tag_korean")
    val GALLERY_PREVIEW_ENABLED = booleanPreferencesKey("gallery_preview_enabled")
    val GALLERY_STATUS_CHANGE_ENABLED = booleanPreferencesKey("gallery_status_change_enabled")
    val GALLERY_RELATED_ENABLED = booleanPreferencesKey("gallery_related_enabled")
    val GALLERY_LIST_UI = stringPreferencesKey("gallery_list_ui")
    val GALLERY_HIDE_MODE = stringPreferencesKey("gallery_hide_mode")
    val PAGE_SIZE = intPreferencesKey("page_size")
    val ONLINE_CURSOR_ENABLED = booleanPreferencesKey("online_cursor_enabled")
    val ONLINE_PAGE_SIZE = intPreferencesKey("online_page_size")
    val VIEW_METHOD = stringPreferencesKey("view_method")
    val GALLERY_LIKE_STATUS_ORDER = stringPreferencesKey("gallery_like_status_order")
    val TAG_LIKE_STATUS_ORDER = stringPreferencesKey("tag_like_status_order")
  }

  // 공통 읽기 로직
  private val settings = context.dataStore.data.catch { exception ->
    if (exception is IOException) emit(emptyPreferences())
    else throw exception
  }

  private fun <T> getPreference(key: Preferences.Key<T>, defaultValue: T): Flow<T> =
    settings.map { preferences -> preferences[key] ?: defaultValue }

  // 공통 쓰기 로직
  private suspend fun <T> setPreference(key: Preferences.Key<T>, value: T) {
    context.dataStore.edit { preferences -> preferences[key] = value }
  }

  /* 외부에서 사용할 메서드들 */
  // 다크모드 관련
  val isDarkMode: Flow<Boolean> = getPreference(Keys.IS_DARK_MODE, false)
  suspend fun setDarkMode(isDark: Boolean) = setPreference(Keys.IS_DARK_MODE, isDark)

  // 이미지 avif포맷으로 요청하는지
  val isAvifFormat: Flow<Boolean> = getPreference(Keys.IS_AVIF_FORMAT, false)
  suspend fun setAvifFormat(flag: Boolean) = setPreference(Keys.IS_AVIF_FORMAT, flag)

  // 만화 자동 넘기기 관련
  internal val autoPlaySettings = settings.map {
    AutoPlaySettings.fromStored(it[Keys.AUTO_PLAY_TENTHS], it[Keys.AUTO_PLAY_PERIOD], it[Keys.IS_AUTO_PLAY_LOOP] ?: false)
  }

  internal suspend fun saveAutoPlaySettings(value: AutoPlaySettings) {
    context.dataStore.edit {
      it[Keys.AUTO_PLAY_TENTHS] = value.tenths
      it[Keys.IS_AUTO_PLAY_LOOP] = value.loop
    }
  }

  // 볼륨 키로 페이징하기 관련
  val isVolumeKeyPaging: Flow<Boolean> = getPreference(Keys.IS_VOLUME_KEY_PAGING, false)
  suspend fun setVolumeKeyPaging(enabled: Boolean) =
    setPreference(Keys.IS_VOLUME_KEY_PAGING, enabled)

  // 태그 한글화
  val tagKorean: Flow<Boolean> = getPreference(Keys.TAG_KOREAN, true)
  suspend fun setTagKorean(enabled: Boolean) = setPreference(Keys.TAG_KOREAN, enabled)

  // 갤러리 상태 창의 미리보기
  val galleryPreviewEnabled: Flow<Boolean> =
    getPreference(Keys.GALLERY_PREVIEW_ENABLED, true)
  suspend fun setGalleryPreviewEnabled(enabled: Boolean) =
    setPreference(Keys.GALLERY_PREVIEW_ENABLED, enabled)

  val galleryStatusChangeEnabled: Flow<Boolean> =
    getPreference(Keys.GALLERY_STATUS_CHANGE_ENABLED, true)
  suspend fun setGalleryStatusChangeEnabled(enabled: Boolean) =
    setPreference(Keys.GALLERY_STATUS_CHANGE_ENABLED, enabled)

  val galleryRelatedEnabled: Flow<Boolean> =
    getPreference(Keys.GALLERY_RELATED_ENABLED, true)
  suspend fun setGalleryRelatedEnabled(enabled: Boolean) =
    setPreference(Keys.GALLERY_RELATED_ENABLED, enabled)

  // 갤러리 리스트 ui
  val galleryListUi: Flow<String> = getPreference(Keys.GALLERY_LIST_UI, "Extended")
  suspend fun setGalleryListUi(v: String) = setPreference(Keys.GALLERY_LIST_UI, v)

  // 갤러리 숨기기 모드
  val galleryHideMode: Flow<String> = getPreference(Keys.GALLERY_HIDE_MODE, "hardHide")
  suspend fun setGalleryHideMode(v: String) = setPreference(Keys.GALLERY_HIDE_MODE, v)

  // 한번에 로드할 갤러리 개수
  val pageSize: Flow<Int> = getPreference(Keys.PAGE_SIZE, 20)
  suspend fun setPageSize(size: Int) = setPreference(Keys.PAGE_SIZE, size)

  val onlineCursorEnabled = getPreference(Keys.ONLINE_CURSOR_ENABLED, false)
  val onlinePageSize = getPreference(Keys.ONLINE_PAGE_SIZE, DEFAULT_ONLINE_PAGE_SIZE)
    .map { if (it in onlinePageSizes) it else DEFAULT_ONLINE_PAGE_SIZE }
  suspend fun setOnlineCursorEnabled(enabled: Boolean) = setPreference(Keys.ONLINE_CURSOR_ENABLED, enabled)
  suspend fun setOnlinePageSize(size: Int) = setPreference(Keys.ONLINE_PAGE_SIZE, size)

  // 만화보기화면 보는 방법
  val mangaViewMode = settings.map {
    MangaViewMode.fromSettings(it[Keys.VIEW_METHOD] ?: "swipe", it[Keys.IS_RTL_MODE] ?: false)
  }

  suspend fun setMangaViewMode(mode: MangaViewMode) {
    context.dataStore.edit { prefs ->
      prefs[Keys.VIEW_METHOD] = mode.method
      mode.rtl?.let { prefs[Keys.IS_RTL_MODE] = it }
    }
  }

  // 갤러리 좋아요 상태 정렬 기준
  val galleryLikeStatusOrder: Flow<String> =
    getPreference(Keys.GALLERY_LIKE_STATUS_ORDER, "statusChangedAt")

  suspend fun setGalleryLikeStatusOrder(order: String) =
    setPreference(Keys.GALLERY_LIKE_STATUS_ORDER, order)

  // 태그 좋아요 상태 정렬 기준
  val tagLikeStatusOrder: Flow<String> =
    getPreference(Keys.TAG_LIKE_STATUS_ORDER, "statusChangedAt")

  suspend fun setTagLikeStatusOrder(order: String) =
    setPreference(Keys.TAG_LIKE_STATUS_ORDER, order)

  // 보일 타입 ID들 관련
  val typeIdList: Flow<List<Long>> = settings.map { enabledTypeIds(it[Keys.TYPE_ID_LIST]) }

  suspend fun setTypeEnabled(id: Long, enabled: Boolean): Boolean {
    var accepted = true
    // 연속 탭도 직전 변경을 반영한 상태에서 검사한다.
    context.dataStore.edit { prefs ->
      val current = enabledTypeIds(prefs[Keys.TYPE_ID_LIST])
      val next = updatedTypeIds(current, id, enabled)
      if (next == null) accepted = false
      else if (next != current) prefs[Keys.TYPE_ID_LIST] = Json.encodeToString(next)
    }
    return accepted
  }
}
