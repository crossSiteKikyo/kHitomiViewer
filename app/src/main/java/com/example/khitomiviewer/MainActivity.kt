package com.example.khitomiviewer

import android.os.Bundle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import com.example.khitomiviewer.repository.AppRepositories
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.khitomiviewer.ui.screens.DatabaseExportImportSettingScreen
import com.example.khitomiviewer.ui.screens.DislikeGalleryScreen
import com.example.khitomiviewer.ui.screens.DislikeTagScreen
import com.example.khitomiviewer.ui.screens.HelpScreen
import com.example.khitomiviewer.ui.screens.SettingScreen
import com.example.khitomiviewer.ui.screens.MenuScreen
import com.example.khitomiviewer.ui.screens.OnlineListScreen
import com.example.khitomiviewer.ui.screens.MyGalleryScreen
import com.example.khitomiviewer.ui.screens.MyTagScreen
import com.example.khitomiviewer.ui.screens.ViewMangaScreen
import com.example.khitomiviewer.ui.BottomBar
import com.example.khitomiviewer.ui.LocalKoreanTags
import com.example.khitomiviewer.ui.LocalAvifThumbnails
import com.example.khitomiviewer.ui.LocalGalleryHideMode
import com.example.khitomiviewer.ui.FloatingActionButton
import com.example.khitomiviewer.ui.GalleryDetailDialog
import com.example.khitomiviewer.ui.GalleryDialog
import com.example.khitomiviewer.ui.TagDialog
import com.example.khitomiviewer.ui.UIEventHandler
import com.example.khitomiviewer.ui.VerticalScrollBar
import com.example.khitomiviewer.ui.screens.RecordScreen
import com.example.khitomiviewer.ui.theme.KHitomiViewerTheme
import com.example.khitomiviewer.viewmodel.AppViewModel
import com.example.khitomiviewer.viewmodel.AppViewModelFactory
import com.example.khitomiviewer.viewmodel.GalleryViewModelKeys
import com.example.khitomiviewer.viewmodel.LocalGalleryViewModelKey
import com.example.khitomiviewer.viewmodel.LocalTagViewModelKey
import com.example.khitomiviewer.viewmodel.TagViewModelKeys
import com.example.khitomiviewer.viewmodel.VolumeKeyEvent

class MainActivity : ComponentActivity() {
  private val appViewModelFactory by lazy { AppViewModelFactory(application) }

  override val defaultViewModelProviderFactory: ViewModelProvider.Factory
    get() = appViewModelFactory

  private val appViewModel: AppViewModel by viewModels { appViewModelFactory }
  override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
    val isSettingOn = appViewModel.isVolumeKeyPagingEnabled.value
    val isPaginationVisible = appViewModel.isPaginationActive.value

    if (isSettingOn && isPaginationVisible) {
      return when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> {
          appViewModel.onVolumeKeyPressed(VolumeKeyEvent.UP)
          true // 시스템 볼륨 바가 뜨지 않게 함
        }

        KeyEvent.KEYCODE_VOLUME_DOWN -> {
          appViewModel.onVolumeKeyPressed(VolumeKeyEvent.DOWN)
          true
        }

        else -> super.onKeyDown(keyCode, event)
      }
    }
    return super.onKeyDown(keyCode, event)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val ready = remember { mutableStateOf<Boolean?>(null) }
      LaunchedEffect(ready.value) {
        if (ready.value == null) {
          ready.value = try {
            withContext(Dispatchers.IO) { AppRepositories.get(application).users.prepare() }
            true
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            android.util.Log.e("UserStore", "사용자 데이터 초기화 실패", e)
            false
          }
        }
      }

      val isDark by appViewModel.isDarkMode.collectAsState(initial = false)
      KHitomiViewerTheme(
        darkTheme = isDark
      ) {
        if (ready.value == true) {
          MainApp()
          LaunchedEffect(Unit) { appViewModel.checkLatestVersionAtAppStart() }
        } else {
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (ready.value == null) Text("사용자 데이터를 확인하고 있어요.")
            else TextButton(onClick = { ready.value = null }) {
              Text("사용자 데이터를 열지 못했습니다. 다시 시도")
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainApp() {
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStackEntry?.destination?.route
  val isViewMangaScreen = currentRoute?.startsWith("ViewMangaScreen") == true
  val shouldShowUtils = !(isViewMangaScreen)
  // 스크롤 하는데 사용되는 변수
  val verticalScrollState: ScrollState = rememberScrollState()
  // 전역 스낵바를 위한 상태
  val snackbarHostState = remember { SnackbarHostState() }
  // 다이얼로그 보일지 말지
  val isTagDialogOpen = remember { mutableStateOf(false) }
  val isGalleryDialogOpen = remember { mutableStateOf(false) }
  val isGalleryDetailDialogOpen = remember { mutableStateOf(false) }
  val galleryViewModelKey = GalleryViewModelKeys.fromRoute(currentRoute)
  val tagViewModelKey = TagViewModelKeys.fromRoute(currentRoute)

  val app: AppViewModel = viewModel()
  val korean by app.tagKorean.collectAsState(true)
  val avif by app.isAvifFormat.collectAsState(false)
  val hideMode by app.galleryHideMode.collectAsState("hardHide")
  CompositionLocalProvider(
    LocalKoreanTags provides korean,
    LocalAvifThumbnails provides avif,
    LocalGalleryHideMode provides hideMode,
    LocalGalleryViewModelKey provides galleryViewModelKey,
    LocalTagViewModelKey provides tagViewModelKey
  ) {
    Scaffold(
      modifier = Modifier.fillMaxSize(),
      snackbarHost = { SnackbarHost(snackbarHostState) },
      floatingActionButton = {
        if (shouldShowUtils && currentRoute != Screen.Online.route) FloatingActionButton(verticalScrollState)
      },
      bottomBar = { if (shouldShowUtils) BottomBar(navController, verticalScrollState) }
    ) { innerPadding ->
      Box(
        modifier = Modifier
          .padding(innerPadding)
          .fillMaxSize()
      ) {
        NavHost(
          navController = navController, startDestination = Screen.Online.route,
          enterTransition = {
            slideIntoContainer(
              AnimatedContentTransitionScope.SlideDirection.Left,
              animationSpec = tween(700)
            )
          },
          exitTransition = {
            slideOutOfContainer(
              AnimatedContentTransitionScope.SlideDirection.Left,
              animationSpec = tween(700)
            )
          },
          popEnterTransition = {
            slideIntoContainer(
              AnimatedContentTransitionScope.SlideDirection.Right,
              animationSpec = tween(700)
            )
          },
          popExitTransition = {
            slideOutOfContainer(
              AnimatedContentTransitionScope.SlideDirection.Right,
              animationSpec = tween(700)
            )
          },
        ) {
          composable(
            Screen.MyGallery.route,
            arguments = listOf(
              navArgument("page") {
                type = NavType.LongType
                defaultValue = 1L
              })
          ) { bse ->
            MyGalleryScreen(
              navController,
              verticalScrollState,
              isTagDialogOpen,
              isGalleryDialogOpen,
              isGalleryDetailDialogOpen,
              bse.arguments?.getLong("page") ?: 1L
            )
          }
          composable(
            Screen.DislikeGallery.route,
            arguments = listOf(
              navArgument("page") {
                type = NavType.LongType
                defaultValue = 1L
              })
          ) { bse ->
            DislikeGalleryScreen(
              navController,
              verticalScrollState,
              isTagDialogOpen,
              isGalleryDialogOpen,
              isGalleryDetailDialogOpen,
              bse.arguments?.getLong("page") ?: 1L
            )
          }
          composable(
            Screen.MyTag.route,
            arguments = listOf(
              navArgument("page") {
                type = NavType.LongType
                defaultValue = 1L
              })
          ) { bse ->
            MyTagScreen(
              navController,
              verticalScrollState,
              isTagDialogOpen,
              bse.arguments?.getLong("page") ?: 1L
            )
          }
          composable(
            Screen.DislikeTag.route,
            arguments = listOf(
              navArgument("page") {
                type = NavType.LongType
                defaultValue = 1L
              })
          ) { bse ->
            DislikeTagScreen(
              navController,
              verticalScrollState,
              isTagDialogOpen,
              bse.arguments?.getLong("page") ?: 1L
            )
          }
          composable(
            Screen.Record.route,
            arguments = listOf(
              navArgument("page") {
                type = NavType.LongType
                defaultValue = 1L
              })
          ) { bse ->
            RecordScreen(
              navController,
              verticalScrollState,
              isTagDialogOpen,
              isGalleryDialogOpen,
              isGalleryDetailDialogOpen,
              bse.arguments?.getLong("page") ?: 1L
            )
          }
          composable(
            Screen.ViewManga.route,
            arguments = listOf(
              navArgument("gId") {
                type = NavType.LongType
                defaultValue = 3861923L
              })
          ) { bse ->
            ViewMangaScreen(
              navController,
              bse.arguments?.getLong("gId") ?: 3861923L
            )
          }
          composable(Screen.Online.route) {
            OnlineListScreen(navController, isTagDialogOpen, isGalleryDialogOpen, isGalleryDetailDialogOpen)
          }
          composable(Screen.Menu.route) {
            MenuScreen(
              navController,
              verticalScrollState
            )
          }
          composable(Screen.Setting.route) {
            SettingScreen(
              verticalScrollState
            )
          }
          composable(Screen.Help.route) {
            HelpScreen(
              verticalScrollState
            )
          }
          composable(Screen.DatabaseExportImport.route) {
            DatabaseExportImportSettingScreen()
          }
        }
      }
      if (currentRoute != Screen.Online.route) VerticalScrollBar(innerPadding, verticalScrollState)
      TagDialog(isTagDialogOpen)
      GalleryDialog(navController, isTagDialogOpen, isGalleryDialogOpen)
      GalleryDetailDialog(
        navController,
        isTagDialogOpen,
        isGalleryDialogOpen,
        isGalleryDetailDialogOpen
      )
      UIEventHandler(snackbarHostState)
    }
  }
}
