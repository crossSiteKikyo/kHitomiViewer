package com.example.khitomiviewer.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import com.example.khitomiviewer.repository.online.OnlineSearch
import com.example.khitomiviewer.repository.online.FeedMode
import com.example.khitomiviewer.repository.online.RankPeriod
import com.example.khitomiviewer.room.entity.Tag
import com.example.khitomiviewer.ui.OnlineSearchDialog
import com.example.khitomiviewer.ui.tag.FilteredTag
import com.example.khitomiviewer.ui.tag.ONLINE_TAG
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
    val dialogs: DialogViewModel = viewModel(activity)
    fun changeTag(tag: Tag) {
        dialogs.setTag(tag)
        tagDialog.value = true
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val layout by app.galleryListUi.collectAsState("Extended")
    val korean by app.tagKorean.collectAsState(true)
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
    var editing by remember { mutableStateOf(false) }
    val state = remember(nav) { nav.getBackStackEntry(Screen.Online.route).savedStateHandle }
    val tapped by state.getStateFlow<Array<String>?>(ONLINE_TAG, null).collectAsState()
    LaunchedEffect(tapped) {
        val values = tapped ?: return@LaunchedEffect
        state.set<Array<String>?>(ONLINE_TAG, null)
        val tag = Tag(name = values[0], koreanName = values[1].ifBlank { null })
        if (tag.name !in model.search.names) {
            model.submit(model.search.copy(tags = model.search.tags + tag))
        }
    }
    val selection = Triple(model.mode, model.period, model.search)
    var previousSelection by remember { mutableStateOf(selection) }
    LaunchedEffect(selection) {
        if (previousSelection != selection) list.scrollToItem(0)
        previousSelection = selection
    }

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

    val back: () -> Unit = {
        when {
            model.search.active -> model.submit(OnlineSearch())
            model.mode != FeedMode.LATEST -> model.select(FeedMode.LATEST)
            else -> nav.popBackStack()
        }
    }
    BackHandler(enabled = !editing && (model.search.active || model.mode != FeedMode.LATEST), onBack = back)

    ProvideGalleryViewModelKey(GalleryViewModelKeys.ONLINE) {
        if (editing) OnlineSearchDialog(model, korean, ::changeTag) { editing = false }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (nav.previousBackStackEntry != null || model.search.active || model.mode != FeedMode.LATEST) IconButton(onClick = back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로")
                }
                Text(Screen.Online.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { editing = true }) {
                    Icon(Icons.Default.Search, "온라인 검색")
                }
                IconButton(onClick = refresh, enabled = !model.refreshing) {
                    Icon(Icons.Default.Refresh, "온라인 목록 새로고침")
                }
            }
            PrimaryTabRow(selectedTabIndex = model.mode.ordinal) {
                FeedMode.entries.forEach { mode ->
                    Tab(selected = model.mode == mode, onClick = { model.select(mode) },
                        text = { Text(mode.label) })
                }
            }
            if (model.mode == FeedMode.RANKING) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    RankPeriod.entries.forEach { period ->
                        FilterChip(selected = model.period == period,
                            onClick = { model.select(FeedMode.RANKING, period) },
                            label = { Text(period.label) })
                    }
                }
            }
            if (model.mode == FeedMode.SUBSCRIPTIONS && model.failedTags > 0) {
                TextButton(onClick = {
                    scope.launch { list.scrollToItem(0) }
                    model.retrySubscriptions()
                }, enabled = !model.loading) {
                    Text("구독 태그 ${model.likedCount}개 중 ${model.failedTags}개 조회 실패 · 다시 시도")
                }
            }
            if (model.search.active) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val query = model.search
                        query.gid?.let { id ->
                            InputChip(selected = true, onClick = { model.submit(query.copy(gid = null)) },
                                label = { Text("gid $id ×") })
                        }
                        query.tags.forEach { tag ->
                            val current = model.currentTag(tag)
                            FilteredTag(current, korean, onLongClick = { changeTag(current) }) {
                                model.submit(query.copy(tags = query.tags - tag))
                            }
                        }
                        if (query.keywords.isNotBlank()) {
                            InputChip(selected = true, onClick = { model.submit(query.copy(keywords = "")) },
                                label = { Text("키워드 · ${query.keywords} ×") })
                        }
                    }
                    TextButton(onClick = { model.submit(OnlineSearch()) }) { Text("전체 해제") }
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
                        if (model.mode == FeedMode.SUBSCRIPTIONS) {
                            Text("좋아요 태그 ${model.likedCount}개 · 싫어요와 모든 유형 포함",
                                Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        GalleryListUiSelect()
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
                                model.end && model.mode == FeedMode.SUBSCRIPTIONS && model.likedCount == 0 ->
                                    Text("태그를 길게 눌러 좋아요를 설정하면 구독할 수 있어요.")
                                model.end && model.failedTags > 0 -> Text("조회에 성공한 구독 결과만 표시했습니다.")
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
