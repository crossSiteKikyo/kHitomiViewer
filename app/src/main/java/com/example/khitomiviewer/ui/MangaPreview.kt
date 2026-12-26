package com.example.khitomiviewer.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.khitomiviewer.viewmodel.GalleryPreviewFile
import com.example.khitomiviewer.viewmodel.HitomiViewModel

@Composable
internal fun MangaPreviewButton(
    pages: List<GalleryPreviewFile>,
    currentPage: Int,
    playing: MutableState<Boolean>,
    onPageSelected: (Int) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    var resumePlayback by remember { mutableStateOf(false) }
    Button(
        shape = RoundedCornerShape(4.dp),
        onClick = {
            resumePlayback = playing.value
            playing.value = false
            open = true
        }
    ) {
        Icon(Icons.Outlined.GridView, "페이지 미리보기")
    }
    if (!open) return

    fun dismiss() {
        open = false
        playing.value = resumePlayback
    }

    val hitomi: HitomiViewModel = viewModel(LocalActivity.current as ComponentActivity)
    val routing = hitomi.mList.toList()
    val useAvif = LocalAvifThumbnails.current
    // Keep page numbers at the bottom right even in the right-to-left reader.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Dialog(
            onDismissRequest = ::dismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.88f)) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("페이지 미리보기", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text("${currentPage + 1} / ${pages.size}", style = MaterialTheme.typography.labelLarge)
                        IconButton(onClick = ::dismiss) { Icon(Icons.Outlined.Close, "닫기") }
                    }
                    MangaPreviewGrid(pages, currentPage, onSelect = { index ->
                        dismiss()
                        onPageSelected(index)
                    }) { file ->
                        PreviewThumbnail(
                            file, useAvif, routing, hitomi.thumbChar2.value, hitomi.thumbChar1.value,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MangaPreviewGrid(
    pages: List<GalleryPreviewFile>,
    currentPage: Int,
    onSelect: (Int) -> Unit,
    thumbnail: @Composable (GalleryPreviewFile) -> Unit
) {
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = currentPage / 3 * 3)
    val shape = RoundedCornerShape(6.dp)
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = grid,
        contentPadding = PaddingValues(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Use the page index as the key. A gallery can contain duplicate image hashes.
        items(pages.size) { index ->
            val file = pages[index]
            val current = index == currentPage
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).aspectRatio(file.previewRatio())
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .then(if (current) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
                    .semantics { selected = current }
                    .clickable(onClickLabel = "${index + 1}페이지로 이동") { onSelect(index) }
            ) {
                thumbnail(file)
                Text(
                    text = (index + 1).toString(),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
                        .background(Color.Black.copy(alpha = 0.76f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
