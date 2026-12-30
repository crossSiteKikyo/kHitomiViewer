package com.example.khitomiviewer.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.example.khitomiviewer.Screen
import com.example.khitomiviewer.repository.online.OnlineSearch
import com.example.khitomiviewer.repository.online.FeedMode
import com.example.khitomiviewer.repository.online.RankPeriod
import com.example.khitomiviewer.room.entity.Tag
import com.example.khitomiviewer.ui.LocalKoreanTags
import com.example.khitomiviewer.ui.OnlineSearchDialog
import com.example.khitomiviewer.ui.tag.FilteredTag
import com.example.khitomiviewer.ui.tag.ONLINE_TAG
import com.example.khitomiviewer.ui.GalleryExtendedCard
import com.example.khitomiviewer.ui.GalleryListBrief
import com.example.khitomiviewer.ui.GalleryListGrid
import com.example.khitomiviewer.ui.GalleryListUiSelect
import com.example.khitomiviewer.ui.traceCard
import com.example.khitomiviewer.ui.GalleryLayout
import com.example.khitomiviewer.ui.FloatingActionButton as ScrollButtons
import com.example.khitomiviewer.ui.VerticalScrollBar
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
    val korean = LocalKoreanTags.current
    val columns = GalleryLayout.from(layout).columns
    val feed = model.active
    val paged = model.paged
    val scroll = feed.scroll
    val pageScroll = if (paged) remember(scroll) { ScrollState(scroll.offset) } else null
    val list = if (!paged) remember(scroll) { LazyListState(scroll.item, scroll.offset) } else null
    DisposableEffect(scroll, paged) {
        onDispose {
            if (list != null) {
                scroll.item = list.firstVisibleItemIndex
                scroll.offset = list.firstVisibleItemScrollOffset
            } else if (pageScroll != null) {
                scroll.offset = pageScroll.value
            }
        }
    }
    val scope = rememberCoroutineScope()
    val rows = feed.rows
    val rowCount = (rows.size + columns - 1) / columns
    var editing by remember { mutableStateOf(false) }
    val state = remember(nav) { nav.getBackStackEntry(Screen.Online.route).savedStateHandle }
    val tapped by state.getStateFlow<Array<String>?>(ONLINE_TAG, null).collectAsState()
    LaunchedEffect(tapped) {
        val values = tapped ?: return@LaunchedEffect
        state.set<Array<String>?>(ONLINE_TAG, null)
        val tag = Tag(name = values[0], koreanName = values[1].ifBlank { null })
        model.submit(OnlineSearch(tags = listOf(tag)))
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

    val pagingKeys = paged && !editing && !tagDialog.value && !galleryDialog.value && !detailDialog.value
    LaunchedEffect(lifecycle, model, pagingKeys) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            app.isPaginationActive.value = pagingKeys
            if (pagingKeys) app.volumeKeyEvent.collect { event ->
                if (app.isVolumeKeyPagingEnabled.value) {
                    when (event) {
                        VolumeKeyEvent.UP -> model.previousPage()
                        VolumeKeyEvent.DOWN -> model.nextPage()
                    }
                }
            }
        }
    }
    if (list != null) {
        val nearEnd by remember(list, rowCount, columns) {
            derivedStateOf {
                val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                rowCount > 0 && (rowCount - last) * columns <= 10
            }
        }
        LaunchedEffect(feed, nearEnd, rows.size, feed.loading) {
            if (feed === model.active && nearEnd && !feed.loading) model.prefetch()
        }
    }
    suspend fun scrollToTop() {
        if (pageScroll != null) pageScroll.scrollTo(0) else list?.scrollToItem(0)
    }
    LaunchedEffect(scroll, feed.refreshing) {
        if (feed.refreshing) scrollToTop()
    }

    val back: () -> Unit = {
        if (model.canGoBack) model.goBack() else nav.popBackStack()
    }
    BackHandler(enabled = !editing && model.canGoBack, onBack = back)

    ProvideGalleryViewModelKey(GalleryViewModelKeys.ONLINE) {
        if (editing) OnlineSearchDialog(model, korean, ::changeTag) { editing = false }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val subscription = model.mode == FeedMode.SUBSCRIPTIONS
                val period = model.period.takeIf { model.mode == FeedMode.RANKING }
                val query = model.search
                if (query.active) {
                    key(query) {
                        Row(
                            Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            query.gid?.let { Text("gid $it", Modifier.padding(6.dp)) }
                            query.tags.forEach { tag ->
                                val current = model.currentTag(tag)
                                FilteredTag(current, korean, singleLine = true, onLongClick = { changeTag(current) })
                            }
                            if (query.keywords.isNotBlank()) {
                                Text(query.keywords, Modifier.padding(6.dp), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                } else {
                    if (!subscription && nav.previousBackStackEntry != null) {
                        IconButton(onClick = back) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로")
                        }
                    }
                    Text(
                        if (subscription) model.mode.label else sortLabel(period),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium
                    )
                }
                IconButton(onClick = { editing = true }) {
                    Icon(Icons.Default.Search, "온라인 검색")
                }
                if (!subscription) {
                    HomeSortMenu(period) { choice ->
                        if (choice == null) model.select(FeedMode.LATEST)
                        else model.select(FeedMode.RANKING, choice)
                    }
                }
                GalleryListUiSelect(layout, app::setGalleryListUi)
            }
            if (model.mode == FeedMode.SUBSCRIPTIONS && feed.failedTags > 0) {
                TextButton(onClick = {
                    scope.launch { scrollToTop() }
                    model.retrySubscriptions()
                }, enabled = !feed.loading) {
                    Text("구독 태그 ${model.likedCount}개 중 ${feed.failedTags}개 조회 실패 · 다시 시도")
                }
            }
            PullToRefreshBox(
                isRefreshing = feed.refreshing, onRefresh = model::refresh,
                modifier = Modifier.fillMaxSize()
            ) {
                if (!paged && layout == "Extended" && renderScrollExperiment(model, nav, tagDialog, galleryDialog)) {
                    return@PullToRefreshBox
                }
                val listModifier = Modifier.fillMaxSize().semantics {
                    stateDescription = "온라인 목록 ${rows.size}건"
                }
                val spacing = Arrangement.spacedBy(4.dp)
                val header: @Composable () -> Unit = {
                    if (paged && (rows.isNotEmpty() || feed.pageNumber > 1)) CursorControls(model, feed)
                    if (model.mode == FeedMode.SUBSCRIPTIONS) {
                        Text("좋아요 태그 ${model.likedCount}개",
                            Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (feed.error != null && rows.isNotEmpty()) {
                        TextButton(onClick = model::retry) { Text("${feed.error} 다시 시도") }
                    }
                }
                val galleryRow: @Composable (Int) -> Unit = { index ->
                    val start = index * columns
                    val group = rows.subList(start, minOf(start + columns, rows.size))
                    when (layout) {
                        "Extended" -> traceCard("Card.extended") {
                            GalleryExtendedCard(group.first(), nav, tagDialog, galleryDialog)
                        }
                        "Brief" -> GalleryListBrief(nav, galleryDialog, detailDialog, group)
                        else -> GalleryListGrid(galleryDialog, detailDialog, group, columns)
                    }
                }
                val footer: @Composable () -> Unit = {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        when {
                            feed.error != null -> {
                                Text(feed.error.orEmpty())
                                TextButton(onClick = model::retry) { Text("다시 시도") }
                            }
                            paged && feed.loading -> if (rows.isEmpty() && !feed.refreshing) CircularProgressIndicator()
                            feed.end && model.mode == FeedMode.SUBSCRIPTIONS && model.likedCount == 0 ->
                                Text("태그를 길게 눌러 좋아요를 설정하면 구독할 수 있어요.")
                            feed.end && feed.failedTags > 0 -> Text("조회에 성공한 구독 결과만 표시했습니다.")
                            paged && rows.isEmpty() && feed.pageNumber > 1 -> Text("이 페이지에 표시할 갤러리가 없습니다")
                            feed.end -> Text(if (rows.isEmpty()) "표시할 갤러리가 없습니다" else "마지막 갤러리입니다")
                            feed.loading || !feed.ready -> if (!feed.refreshing) CircularProgressIndicator()
                            !paged -> TextButton(onClick = model::more) { Text("더 불러오기") }
                        }
                    }
                }
                if (pageScroll != null) {
                    Column(
                        listModifier.verticalScroll(pageScroll).padding(bottom = 72.dp),
                        verticalArrangement = spacing
                    ) {
                        header()
                        repeat(rowCount) { index ->
                            key(rows[index * columns].gId) { galleryRow(index) }
                        }
                        if (rows.isNotEmpty()) CursorControls(model, feed)
                        footer()
                    }
                    Box(Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
                        ScrollButtons(pageScroll)
                    }
                    VerticalScrollBar(PaddingValues(0.dp), pageScroll)
                } else {
                    LazyColumn(
                        state = checkNotNull(list),
                        modifier = listModifier,
                        verticalArrangement = spacing
                    ) {
                        item(key = "controls") { header() }
                        items(rowCount, key = { rows[it * columns].gId }) { index -> galleryRow(index) }
                        item(key = "footer") { footer() }
                    }
                }
            }
        }
    }
}

@Composable
private fun CursorControls(model: OnlineListViewModel, feed: FeedState) {
    val canGoBack = feed.pageNumber > 1 && !feed.loading
    val pager = feed.pages
    val canJump = pager != null && !pager.calculating && !feed.loading
    val padding = PaddingValues(horizontal = 4.dp)
    var editing by remember(feed, pager) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = model::firstPage, enabled = canGoBack, contentPadding = padding) { Text("<< 처음") }
        TextButton(onClick = model::previousPage, enabled = canGoBack, contentPadding = padding) { Text("< 이전") }
        if (feed.loading) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .clickable(enabled = canJump, role = Role.Button, onClickLabel = "페이지 이동") { editing = true },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("${feed.pageNumber}페이지", style = MaterialTheme.typography.labelLarge,
                    color = if (canJump) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                if (pager != null) {
                    val total = when {
                        pager.exact -> "총 ${pager.totalPages}페이지"
                        pager.calculating -> "계산 중…"
                        else -> "약 ${pager.totalPages}페이지"
                    }
                    Text(total, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        TextButton(onClick = model::nextPage, enabled = !feed.loading && !feed.end, contentPadding = padding) { Text("다음 >") }
        TextButton(onClick = model::lastPage, enabled = canJump && !feed.end, contentPadding = padding) { Text("끝 >>") }
    }
    if (editing && pager != null) {
        PageJumpDialog(pager.totalPages, pager.exact, onDismiss = { editing = false }) {
            editing = false
            model.goToPage(it)
        }
    }
}

@Composable
private fun PageJumpDialog(total: Int, exact: Boolean, onDismiss: () -> Unit, onJump: (Int) -> Unit) {
    var input by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val page = input.toIntOrNull()?.takeIf { it in 1..total }
    val submit = { if (page != null) onJump(page) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("페이지 이동") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { if (it.all(Char::isDigit)) input = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                label = { Text("페이지 번호") },
                singleLine = true,
                isError = input.isNotEmpty() && page == null,
                supportingText = {
                    Text(if (exact) "1~${total}페이지" else "1~${total}페이지 (예상)")
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() })
            )
            LaunchedEffect(focus) { focus.requestFocus() }
        },
        confirmButton = { TextButton(enabled = page != null, onClick = submit) { Text("이동") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

private fun sortLabel(period: RankPeriod?) = period?.let { "인기순 (${it.label})" } ?: "최신순"

@Composable
private fun HomeSortIcon(period: RankPeriod?) {
    val letter = when (period) {
        null -> return Icon(Icons.Default.AccessTime, contentDescription = null)
        RankPeriod.TODAY -> "D"
        RankPeriod.WEEK -> "W"
        RankPeriod.MONTH -> "M"
        RankPeriod.YEAR -> "Y"
    }
    // 글자 크기 설정과 관계없이 옆 아이콘과 같은 크기로 맞춘다.
    Box(Modifier.size(24.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(
            letter,
            fontSize = with(LocalDensity.current) { 22.dp.toSp() },
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun HomeSortMenu(current: RankPeriod?, onSelect: (RankPeriod?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics {
                contentDescription = "정렬 기준"
                stateDescription = sortLabel(current)
            }
        ) {
            HomeSortIcon(current)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (period in listOf(null) + RankPeriod.entries) {
                val checked = period == current
                DropdownMenuItem(
                    modifier = Modifier.semantics { selected = checked },
                    text = { Text(sortLabel(period)) },
                    leadingIcon = { HomeSortIcon(period) },
                    trailingIcon = {
                        if (checked) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                    },
                    onClick = {
                        expanded = false
                        onSelect(period)
                    }
                )
            }
        }
    }
}
