package com.example.khitomiviewer.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.example.khitomiviewer.Screen
import com.example.khitomiviewer.ui.GalleryExtendedCard
import com.example.khitomiviewer.ui.GalleryListBrief
import com.example.khitomiviewer.ui.GalleryListGrid
import com.example.khitomiviewer.ui.GalleryListUiSelect
import com.example.khitomiviewer.viewmodel.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineListScreen(
    nav: NavHostController,
    tagDialog: MutableState<Boolean>,
    galleryDialog: MutableState<Boolean>,
    detailDialog: MutableState<Boolean>
) {
    val activity = LocalActivity.current as ComponentActivity
    val app: AppViewModel = viewModel(activity)
    val model: OnlineListViewModel = viewModel(factory = activity.defaultViewModelProviderFactory)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val layout by app.galleryListUi.collectAsState("Extended")
    val columns = when (layout) {
        "Grid" -> 2
        "Grid3" -> 3
        "Grid4" -> 4
        "Grid5" -> 5
        else -> 1
    }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val rows = model.rows
    val rowCount = (rows.size + columns - 1) / columns

    DisposableEffect(lifecycle, model) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    app.isPaginationActive.value = false
                    model.start()
                }
                Lifecycle.Event.ON_STOP -> model.stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            model.stop()
        }
    }

    val nearEnd by remember(list, rowCount, columns) {
        derivedStateOf {
            val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            rowCount > 0 && (rowCount - last) * columns <= 10
        }
    }
    LaunchedEffect(nearEnd, rows.size, model.loading) {
        if (nearEnd && !model.loading) model.prefetch()
    }
    val refresh = {
        scope.launch { list.scrollToItem(0) }
        model.refresh()
    }

    ProvideGalleryViewModelKey(GalleryViewModelKeys.ONLINE) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { nav.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로")
                }
                Text(Screen.Online.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = {
                    if (nav.previousBackStackEntry?.destination?.route == Screen.List.route) {
                        nav.popBackStack()
                    } else nav.navigate(Screen.List.createRoute())
                }) { Text("기존 목록") }
                IconButton(onClick = refresh, enabled = !model.refreshing) {
                    Icon(Icons.Default.Refresh, "온라인 목록 새로고침")
                }
            }
            PullToRefreshBox(
                isRefreshing = model.refreshing, onRefresh = refresh,
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    state = list, modifier = Modifier.fillMaxSize().semantics {
                        stateDescription = "온라인 목록 ${rows.size}건"
                    },
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item(key = "controls") {
                        GalleryListUiSelect()
                        val four = model.firstFourMs?.let { "${it}ms" } ?: "—"
                        val twenty = model.firstTwentyMs?.let { "${it}ms" } ?: "—"
                        Text(
                            "목록 정보 · 첫 4건 $four · 20건 $twenty",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (model.error != null && rows.isNotEmpty()) {
                            TextButton(onClick = model::retry) { Text("${model.error} 다시 시도") }
                        }
                    }
                    items(rowCount, key = { rows[it * columns].gId }) { index ->
                        val start = index * columns
                        val group = rows.subList(start, minOf(start + columns, rows.size))
                        when (layout) {
                            "Extended" -> GalleryExtendedCard(group.first(), nav, tagDialog, galleryDialog)
                            "Brief" -> GalleryListBrief(nav, galleryDialog, detailDialog, group)
                            else -> GalleryListGrid(galleryDialog, detailDialog, group, columns)
                        }
                    }
                    item(key = "footer") {
                        Column(
                            Modifier.fillMaxWidth().padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            when {
                                model.error != null -> {
                                    Text(model.error.orEmpty())
                                    TextButton(onClick = model::retry) { Text("다시 시도") }
                                }
                                model.end -> Text(if (rows.isEmpty()) "표시할 갤러리가 없습니다" else "마지막 갤러리입니다")
                                model.loading || !model.ready -> if (!model.refreshing) CircularProgressIndicator()
                                else -> TextButton(onClick = model::more) { Text("더 불러오기") }
                            }
                        }
                    }
                }
            }
        }
    }
}
