package com.example.khitomiviewer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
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
    val invalidId = gid.isNotEmpty() && (gid.toIntOrNull() ?: 0) <= 0
    var selected by remember { mutableStateOf(model.search.tags) }
    val keyword = input.text.trim()
    var matches by remember(keyword, selected) { mutableStateOf<List<Tag>?>(null) }
    var failed by remember(keyword, selected) { mutableStateOf(false) }
    LaunchedEffect(keyword, selected) {
        if (keyword.isEmpty()) return@LaunchedEffect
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

    fun submit() {
        if (invalidId) return
        model.submit(OnlineSearch(selected, keyword, gid.toIntOrNull()))
        dismiss()
    }

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = dismiss) { Icon(Icons.Default.Close, "검색 닫기") }
                    Text("온라인 검색", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = {
                        selected = emptyList()
                        gid = ""
                        input = TextFieldValue()
                    }) { Text("초기화") }
                    Button(onClick = ::submit, enabled = !invalidId) { Text("검색") }
                }
                OutlinedTextField(
                    input, { input = it }, Modifier.fillMaxWidth().onFocusChanged { searchFocused = it.isFocused },
                    label = { Text("태그 또는 키워드 검색") }, singleLine = true,
                    placeholder = { Text("한글 또는 원어로 입력") },
                    trailingIcon = {
                        if (input.text.isNotEmpty()) {
                            IconButton(onClick = { input = TextFieldValue() }) {
                                Icon(Icons.Default.Close, "검색어 지우기")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() })
                )
                Column(Modifier.verticalScroll(optionsScroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (showPrefixes) {
                        TagPrefixGrid(korean) { prefix ->
                            input = TextFieldValue(prefix, TextRange(prefix.length))
                        }
                    }
                    if (selected.isNotEmpty()) {
                        Text("선택한 태그 · ${selected.size}개", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            selected.forEach { tag ->
                                val current = model.currentTag(tag)
                                FilteredTag(current, korean, onLongClick = { changeTag(current) },
                                    onRemove = { selected = selected - tag })
                            }
                        }
                    }
                    if (keyword.isNotEmpty()) {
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
                    if (model.mode != FeedMode.SUBSCRIPTIONS) {
                        Text("유형 · 변경 즉시 적용", style = MaterialTheme.typography.labelLarge)
                        SelectType()
                    }
                    OutlinedTextField(
                        gid, { text -> gid = text.filter { it in '0'..'9' } }, Modifier.fillMaxWidth(),
                        label = { Text("갤러리 번호 (gid)") }, singleLine = true, isError = invalidId,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() })
                    )
                    Spacer(Modifier.height(12.dp))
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
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        val columns = if (maxWidth >= 300.dp * LocalDensity.current.fontScale) 3 else 2
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (items in entries.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Row(
            Modifier.clickable(role = Role.Button, onClickLabel = "검색창에 접두사 입력") { onSelect(prefix) }
                .heightIn(min = 48.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(prefix, style = MaterialTheme.typography.labelLarge)
                if (label != null) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = LocalContentColor.current.copy(alpha = 0.75f))
                }
            }
            Icon(Icons.Filled.NorthWest, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}
