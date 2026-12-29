package com.example.khitomiviewer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.khitomiviewer.repository.online.OnlineSearch
import com.example.khitomiviewer.ui.tag.displayName
import com.example.khitomiviewer.ui.tag.suggestionDisplayName

internal fun OnlineSearch.historyLabel(korean: Boolean, ambiguous: Set<String> = emptySet()): String = buildList {
    tags.forEach { tag ->
        val name = tag.displayName(korean)
        add(if (name in ambiguous) tag.suggestionDisplayName(korean) else name)
    }
    if (keywords.isNotBlank()) add("“$keywords”")
    gid?.let { add("#$it") }
}.joinToString(" · ")

internal fun ambiguousTagNames(entries: List<OnlineSearch>): Set<String> =
    entries.flatMap { it.tags }.distinctBy { it.name }
        .groupingBy { it.displayName(true) }.eachCount().filterValues { it > 1 }.keys

@Composable
private fun SearchFavoriteButton(label: String, favorite: Boolean, onChange: (Boolean) -> Unit) {
    IconToggleButton(checked = favorite, onCheckedChange = onChange, modifier = Modifier.size(40.dp)) {
        Icon(
            if (favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
            if (favorite) "$label 즐겨찾기 해제" else "$label 즐겨찾기 추가",
            Modifier.size(20.dp)
        )
    }
}

@Composable
internal fun SavedSearchLists(
    recent: List<OnlineSearch>,
    favorites: List<OnlineSearch>,
    showFavorites: Boolean,
    listState: LazyListState,
    onTabChange: (Boolean) -> Unit,
    korean: Boolean,
    onSearch: (OnlineSearch) -> Unit,
    onFavorite: (OnlineSearch, Boolean) -> Unit,
    onRemove: (OnlineSearch) -> Unit,
    onClear: () -> Unit
) {
    val favoriteKeys = remember(favorites) { favorites.mapTo(mutableSetOf()) { it.key } }
    val ambiguous = remember(recent, favorites, korean) {
        if (korean) ambiguousTagNames(recent + favorites) else emptySet()
    }
    var confirmClear by remember { mutableStateOf(false) }
    val entries = if (showFavorites) favorites else recent
    TabRow(selectedTabIndex = if (showFavorites) 1 else 0) {
        Tab(selected = !showFavorites, onClick = { onTabChange(false) }, modifier = Modifier.heightIn(min = 40.dp)) {
            Text("최근 검색 (${recent.size})", style = MaterialTheme.typography.labelLarge)
        }
        Tab(selected = showFavorites, onClick = { onTabChange(true) }, modifier = Modifier.heightIn(min = 40.dp)) {
            Text("즐겨찾기 (${favorites.size})", style = MaterialTheme.typography.labelLarge)
        }
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        if (entries.isEmpty()) {
            item {
                Text(
                    if (showFavorites) "최근 검색에서 별표를 눌러 즐겨찾기를 추가하세요." else "최근 검색 기록이 없습니다.",
                    Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(entries) { query ->
            val label = query.historyLabel(korean, ambiguous)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.weight(1f)
                        .clickable(role = Role.Button, onClickLabel = "다시 검색") { onSearch(query) }
                        .heightIn(min = 40.dp).padding(vertical = 3.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(label, style = MaterialTheme.typography.bodyMedium)
                }
                SearchFavoriteButton(label, query.key in favoriteKeys) { onFavorite(query, it) }
                if (!showFavorites) {
                    IconButton(onClick = { onRemove(query) }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.Close, "$label 검색 기록 삭제", Modifier.size(18.dp))
                    }
                }
            }
        }
        if (!showFavorites && recent.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { confirmClear = true }) {
                        Text("전체 삭제", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("최근 검색 기록을 모두 삭제할까요?") },
            text = { Text("삭제한 기록은 복구할 수 없습니다. 즐겨찾는 검색은 유지됩니다.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClear()
                }) { Text("기록 삭제", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("취소") } }
        )
    }
}
