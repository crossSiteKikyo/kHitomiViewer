package com.example.khitomiviewer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.example.khitomiviewer.repository.online.LibraryItem
import com.example.khitomiviewer.repository.online.Shelf
import com.example.khitomiviewer.viewmodel.activityGalleryViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun SavedGalleryList(
    nav: NavHostController, tagDialog: MutableState<Boolean>, galleryDialog: MutableState<Boolean>,
    detailDialog: MutableState<Boolean>, shelf: Shelf, page: Long, order: String,
    layout: String, move: (Long) -> Unit
) {
    val model = activityGalleryViewModel()
    val size by model.pageSize.collectAsState()
    var retry by remember { mutableIntStateOf(0) }
    var items by remember(page, order, size) { mutableStateOf<List<LibraryItem>?>(null) }
    var current by remember(page) { mutableLongStateOf(page) }
    LaunchedEffect(page, order, size, shelf, retry) {
        model.library.galleries(shelf, order, page, size).collectLatest { (slice, tags) ->
            current = slice.page
            model.maxPage = slice.pages
            items = slice.items.map { LibraryItem(it) }
            coroutineScope {
                slice.items.forEachIndexed { index, state ->
                    launch {
                        val item = model.library.rows(listOf(state), tags).single()
                        items = items.orEmpty().toMutableList().apply { set(index, item) }
                    }
                }
            }
        }
    }
    Pagination(false, current, model.maxPage, move)
    val entries = items
    when {
        entries == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        entries.isEmpty() -> Text("결과가 없습니다", Modifier.padding(12.dp))
        else -> {
            val columns = when (layout) {
                "Extended", "Brief" -> 1
                else -> layout.removePrefix("Grid").toIntOrNull()?.coerceIn(2, 5) ?: 2
            }
            if (entries.any { it.error != null }) {
                TextButton(onClick = { retry++ }) { Text("불러오지 못한 항목 다시 시도") }
            }
            for (group in entries.chunked(columns)) {
                val rows = group.mapNotNull { it.row }
                if (rows.isNotEmpty()) key(rows.map { it.gId }) {
                    when (layout) {
                        "Extended" -> GalleryExtendedCard(rows.first(), nav, tagDialog, galleryDialog)
                        "Brief" -> GalleryListBrief(nav, galleryDialog, detailDialog, rows)
                        else -> GalleryListGrid(galleryDialog, detailDialog, rows, columns)
                    }
                }
                for (entry in group) if (entry.row == null) key(entry.state.gId) {
                    val id = entry.state.gId
                    val last = entry.state.lastReadPage
                    val action = when (shelf) {
                        Shelf.HISTORY -> "기록 삭제"
                        Shelf.LIKED -> "좋아요 해제"
                        Shelf.DISLIKED -> "싫어요 해제"
                    }
                    var confirm by remember { mutableStateOf(false) }
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text("gid $id" + if (last > 0) " · 마지막 ${last}페이지" else "")
                        if (entry.error == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else {
                            Text(entry.error)
                            TextButton(onClick = { confirm = true }) { Text(action) }
                        }
                    }
                    if (confirm) AlertDialog(
                        onDismissRequest = { confirm = false },
                        title = { Text("gid $id · $action") },
                        confirmButton = {
                            TextButton(onClick = {
                                confirm = false
                                if (shelf == Shelf.HISTORY) model.resetGalleryRecord(id) {}
                                else model.clearPreference(id)
                            }) { Text("확인") }
                        },
                        dismissButton = { TextButton(onClick = { confirm = false }) { Text("취소") } }
                    )
                }
            }
        }
    }
    Pagination(true, current, model.maxPage, move)
}
