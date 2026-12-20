package com.example.khitomiviewer

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ImportExport
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PictureInPicture
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(
  val route: String,
  val title: String,
  val icon: ImageVector = Icons.Filled.Home
) {
  data object MyGallery :
    Screen("MyGalleryScreen?page={page}", "좋아요한 갤러리들", Icons.Outlined.Collections) {
    fun createRoute(page: Long = 1L): String {
      return "MyGalleryScreen?page=${page}"
    }
  }

  data object DislikeGallery :
    Screen("DislikeGalleryScreen?page={page}", "싫어요한 갤러리들", Icons.Outlined.Block) {
    fun createRoute(page: Long = 1L): String {
      return "DislikeGalleryScreen?page=${page}"
    }
  }

  data object MyTag :
    Screen("MyTagScreen?page={page}", "좋아요한 태그들", Icons.Outlined.Sell) {
    fun createRoute(page: Long = 1L): String {
      return "MyTagScreen?page=${page}"
    }
  }

  data object DislikeTag :
    Screen("DislikeTagScreen?page={page}", "싫어요한 태그들", Icons.Outlined.Block) {
    fun createRoute(page: Long = 1L): String {
      return "DislikeTagScreen?page=${page}"
    }
  }

  data object Record :
    Screen("RecordScreen?page={page}", "기록", Icons.Outlined.History) {
    fun createRoute(page: Long = 1L): String {
      return "RecordScreen?page=${page}"
    }
  }

  data object ViewManga :
    Screen("ViewMangaScreen?gId={gId}", "만화보기", Icons.Outlined.PictureInPicture) {
    fun createRoute(gId: Long): String = "ViewMangaScreen?gId=$gId"
  }

  // 인자가 없는 화면
  data object Online : Screen("OnlineScreen", "온라인 목록", Icons.Outlined.Home)
  data object Menu : Screen("MenuScreen", "메뉴", Icons.Outlined.Menu)
  data object Setting : Screen("SettingScreen", "세팅", Icons.Outlined.Settings)
  data object Help : Screen("HelpScreen", "도움말", Icons.AutoMirrored.Outlined.HelpOutline)
  data object DatabaseExportImport :
    Screen(
      "DatabaseExportImportSettingScreen",
      "db 내보내기/가져오기",
      Icons.Outlined.ImportExport
    )
}
