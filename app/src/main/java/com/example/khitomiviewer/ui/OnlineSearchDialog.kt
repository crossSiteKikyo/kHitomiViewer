package com.example.khitomiviewer.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.khitomiviewer.repository.online.OnlineSearch
import com.example.khitomiviewer.repository.online.FeedMode
import com.example.khitomiviewer.repository.online.tagPrefixes
import com.example.khitomiviewer.repository.online.mergeSuggestions
import kotlinx.coroutines.withTimeoutOrNull
import com.example.khitomiviewer.room.entity.Tag
import com.example.khitomiviewer.ui.common.CustomTextField
import com.example.khitomiviewer.ui.tag.FilteredTag
import com.example.khitomiviewer.viewmodel.OnlineListViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
internal fun OnlineSearchDialog(model: OnlineListViewModel, korean: Boolean, changeTag: (Tag) -> Unit, dismiss: () -> Unit) {
    var input by remember { mutableStateOf(TextFieldValue(model.search.keywords, TextRange(model.search.keywords.length))) }
    var searchFocused by remember { mutableStateOf(false) }
    val showPrefixes = searchFocused && input.text.isEmpty()
    val optionsScroll = rememberScrollState()
    LaunchedEffect(showPrefixes) {
        if (showPrefixes) optionsScroll.scrollTo(0)
    }
    var gid by remember { mutableStateOf(model.search.gid?.toString().orEmpty()) }
    var showGid by remember { mutableStateOf(gid.isNotEmpty()) }
    val gidFocus = remember { FocusRequester() }
    val invalidId = gid.isNotEmpty() && (gid.toIntOrNull() ?: 0) <= 0
    var selected by remember { mutableStateOf(model.search.tags) }
    val keyword = input.text.trim()
    val recent by model.recentSearches.collectAsState(initial = emptyList())
    val favorites by model.favoriteSearches.collectAsState(initial = emptyList())
    var showFavorites by remember { mutableStateOf(false) }
    val recentScroll = rememberLazyListState()
    val favoritesScroll = rememberLazyListState()
    val context = LocalContext.current.applicationContext
    val deleteFailed = { Toast.makeText(context, "검색 기록을 삭제하지 못했어요.", Toast.LENGTH_SHORT).show() }
    val showSaved = keyword.isEmpty() || (!searchFocused && keyword == model.search.keywords)
    var matches by remember(keyword, selected) { mutableStateOf<List<Tag>?>(null) }
    var failed by remember(keyword, selected) { mutableStateOf(false) }
    LaunchedEffect(keyword, selected, showSaved) {
        if (showSaved) return@LaunchedEffect
        delay(150)
        try {
            matches = model.suggestions(keyword, selected).takeIf { it.isNotEmpty() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
        delay(150)
        try {
            val remote = withTimeoutOrNull(3000) { model.remoteSuggestions(keyword) }.orEmpty()
            if (remote.isNotEmpty()) {
                matches = mergeSuggestions(matches.orEmpty(), remote, selected, keyword)
                failed = false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: java.io.IOException) {
            // Missing prefixes (404) and offline lookups leave local suggestions usable.
        }
        if (matches == null) matches = emptyList()
    }

    fun add(tag: Tag) {
        if (selected.none { it.name == tag.name }) selected = selected + tag
        input = TextFieldValue()
    }

    fun runSearch(query: OnlineSearch) {
        model.submit(query)
        dismiss()
    }

    fun submit() {
        if (!invalidId) runSearch(OnlineSearch(selected, keyword, gid.toIntOrNull()))
    }

    fun setFavorite(query: OnlineSearch, enabled: Boolean) {
        model.setFavoriteSearch(query, enabled) {
            Toast.makeText(context, "검색 즐겨찾기를 변경하지 못했어요.", Toast.LENGTH_SHORT).show()
        }
    }

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = dismiss) { Icon(Icons.Default.Close, "검색 닫기") }
                    Text("검색", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    TextButton(
                        onClick = { showGid = !showGid },
                        modifier = Modifier.semantics {
                            val state = if (showGid) "번호 입력란 펼침" else "번호 입력란 접힘"
                            stateDescription = if (gid.isEmpty()) state else "$state, 갤러리 번호 $gid"
                        },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        colors = when {
                            invalidId -> ButtonDefaults.textButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                            gid.isNotEmpty() -> ButtonDefaults.filledTonalButtonColors()
                            else -> ButtonDefaults.textButtonColors()
                        }
                    ) { Text("# 번호검색") }
                    TextButton(onClick = {
                        selected = emptyList()
                        gid = ""
                        showGid = false
                        input = TextFieldValue()
                    }) { Text("초기화") }
                    Button(
                        onClick = ::submit, enabled = !invalidId,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                    ) { Text("검색") }
                }
                if (model.mode != FeedMode.SUBSCRIPTIONS) {
                    SelectType()
                    Spacer(Modifier.height(4.dp))
                }
                CustomTextField(
                    input, { input = it },
                    Modifier.fillMaxWidth().heightIn(min = 40.dp)
                        .semantics { contentDescription = "태그 또는 키워드 검색" }
                        .onFocusChanged { searchFocused = it.isFocused },
                    singleLine = true,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    placeholder = { Text("태그 또는 키워드 검색") },
                    trailingIcon = if (input.text.isEmpty()) null else {
                        {
                            IconButton(onClick = { input = TextFieldValue() }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Default.Close, "검색어 지우기", Modifier.size(18.dp))
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() })
                )
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                    // 키보드나 여러 줄의 선택 태그가 목록을 전부 가리지 않도록 한다.
                    val reserved = minOf(maxHeight * 0.5f, if (showSaved) 124.dp else 84.dp)
                    val maxOptionsHeight = maxHeight - reserved
                    Column(Modifier.fillMaxSize()) {
                        Column(
                            Modifier.heightIn(max = maxOptionsHeight)
                                .verticalScroll(optionsScroll).padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (showPrefixes) {
                                TagPrefixGrid(korean) { prefix ->
                                    input = TextFieldValue(prefix, TextRange(prefix.length))
                                }
                            }
                            if (selected.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    selected.forEach { tag ->
                                        val current = model.currentTag(tag)
                                        FilteredTag(current, korean, onLongClick = { changeTag(current) },
                                            onRemove = { selected = selected - tag })
                                    }
                                }
                            }
                            if (showGid) {
                                CustomTextField(
                                    gid, { text -> gid = text.filter { it in '0'..'9' } },
                                    Modifier.fillMaxWidth().heightIn(min = 40.dp)
                                        .focusRequester(gidFocus)
                                        .semantics { contentDescription = "갤러리 번호 (gid)" },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    placeholder = { Text("갤러리 번호 (gid)") }, singleLine = true, isError = invalidId,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { submit() })
                                )
                                LaunchedEffect(Unit) {
                                    if (gid.isEmpty()) gidFocus.requestFocus()
                                }
                            }
                        }
                        if (showSaved) {
                            SavedSearchLists(
                                recent = recent,
                                favorites = favorites,
                                showFavorites = showFavorites,
                                listState = if (showFavorites) favoritesScroll else recentScroll,
                                onTabChange = { showFavorites = it },
                                onFavorite = ::setFavorite,
                                korean = korean,
                                onSearch = ::runSearch,
                                onRemove = { model.removeRecentSearch(it, deleteFailed) },
                                onClear = { model.clearRecentSearches(deleteFailed) }
                            )
                        } else {
                            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                                when {
                                    failed -> Text("추천 태그를 불러오지 못했어요. 키워드 검색은 가능해요.")
                                    matches == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                                    matches.isNullOrEmpty() -> Text("일치하는 추천 태그가 없어요.", style = MaterialTheme.typography.bodySmall)
                                    else -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        matches.orEmpty().forEach { tag ->
                                            FilteredTag(model.currentTag(tag), korean) { add(tag) }
                                        }
                                    }
                                }
                                if (selected.none { it.name == keyword } && matches.orEmpty().none { it.name == keyword }) {
                                    TextButton(onClick = { add(Tag(name = keyword)) }) {
                                        Text("원어 태그 직접 추가 · $keyword")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TagPrefixGrid(korean: Boolean, onSelect: (String) -> Unit) {
    val entries = remember(korean) {
        buildList<Pair<String, String?>> {
            if (korean) {
                for (label in listOf("패러디", "캐릭터", "남성", "여성")) add("$label:" to null)
            }
            for ((label, prefix) in tagPrefixes) {
                add("$prefix:" to if (prefix == "parody") "시리즈" else label)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / (86.dp * LocalDensity.current.fontScale)).toInt().coerceIn(2, 5)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            for (items in entries.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    for ((prefix, label) in items) {
                        TagPrefixButton(prefix, label, Modifier.weight(1f), onSelect)
                    }
                    if (items.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TagPrefixButton(prefix: String, label: String?, modifier: Modifier, onSelect: (String) -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Column(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "검색창에 접두사 입력") { onSelect(prefix) }
                .heightIn(min = 38.dp).padding(horizontal = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(prefix, style = MaterialTheme.typography.labelMedium)
            if (label != null) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = LocalContentColor.current.copy(alpha = 0.75f))
            }
        }
    }
}
