package com.example.khitomiviewer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.khitomiviewer.repository.online.OnlineSearch
import com.example.khitomiviewer.repository.online.FeedMode
import com.example.khitomiviewer.room.entity.Tag
import com.example.khitomiviewer.ui.tag.FilteredTag
import com.example.khitomiviewer.viewmodel.OnlineListViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
internal fun OnlineSearchDialog(model: OnlineListViewModel, korean: Boolean, dismiss: () -> Unit) {
    var title by remember { mutableStateOf(model.search.title) }
    var selected by remember { mutableStateOf(model.search.tags) }
    var input by remember { mutableStateOf("") }
    val keyword = input.trim()
    var matches by remember(keyword, selected) { mutableStateOf<List<Tag>?>(null) }
    var failed by remember(keyword, selected) { mutableStateOf(false) }
    LaunchedEffect(keyword, selected) {
        if (keyword.isEmpty()) return@LaunchedEffect
        delay(150)
        try {
            matches = model.suggestions(keyword, selected)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }

    fun add(tag: Tag) {
        if (selected.none { it.name == tag.name }) selected = selected + tag
        input = ""
    }

    fun submit() {
        model.submit(OnlineSearch(selected, title.trim()))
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
                        title = ""
                        input = ""
                    }) { Text("초기화") }
                    Button(onClick = ::submit, enabled = keyword.isEmpty()) { Text("검색") }
                }
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        input, { input = it }, Modifier.fillMaxWidth(),
                        label = { Text("태그 검색") }, singleLine = true,
                        placeholder = { Text("한글 또는 원어로 입력") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            matches?.singleOrNull()?.let(::add)
                        })
                    )
                    if (keyword.isNotEmpty()) {
                        Text("목록에서 태그를 선택하세요", style = MaterialTheme.typography.bodySmall)
                        when {
                            failed -> Text("추천 태그를 불러오지 못했습니다.")
                            matches == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                            else -> matches.orEmpty().forEach { tag ->
                                Box(Modifier.heightIn(min = 40.dp), contentAlignment = Alignment.CenterStart) {
                                    FilteredTag(tag) { add(tag) }
                                }
                            }
                        }
                        if (selected.none { it.name == keyword } && matches.orEmpty().none { it.name == keyword }) {
                            TextButton(onClick = { add(Tag(name = keyword)) }) {
                                Text("원어 태그 직접 추가 · $keyword")
                            }
                        }
                    }
                    Text("선택한 태그 모두 포함 (AND) · ${selected.size}개", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        selected.forEach { tag ->
                            InputChip(
                                selected = true, onClick = { selected = selected - tag },
                                label = { Text(if (korean) tag.koreanName ?: tag.name else tag.name) },
                                trailingIcon = { Icon(Icons.Default.Close, "${tag.name} 삭제") }
                            )
                        }
                    }
                    OutlinedTextField(
                        title, { title = it }, Modifier.fillMaxWidth(),
                        label = { Text("제목 부분 검색") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { if (keyword.isEmpty()) submit() })
                    )
                    if (model.mode != FeedMode.SUBSCRIPTIONS) {
                        Text("유형 · 변경 즉시 적용", style = MaterialTheme.typography.labelLarge)
                        SelectType()
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}
