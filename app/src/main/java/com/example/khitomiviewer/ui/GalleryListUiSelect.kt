package com.example.khitomiviewer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

internal enum class GalleryLayout(val key: String, val label: String, val columns: Int = 1) {
    EXTENDED("Extended", "확장"),
    BRIEF("Brief", "간략히"),
    GRID2("Grid", "그리드2", 2),
    GRID3("Grid3", "그리드3", 3),
    GRID4("Grid4", "그리드4", 4),
    GRID5("Grid5", "그리드5", 5);

    companion object {
        fun from(key: String) = entries.firstOrNull { it.key == key } ?: EXTENDED
    }
}

@Composable
internal fun GalleryListUiSelect(layout: String, onSelect: (String) -> Unit) {
    val current = GalleryLayout.from(layout)
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics {
                contentDescription = "목록 유형"
                stateDescription = current.label
            }
        ) { LayoutIcon(current) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (option in GalleryLayout.entries) {
                val checked = option == current
                DropdownMenuItem(
                    modifier = Modifier.semantics { selected = checked },
                    text = { Text(option.label) },
                    leadingIcon = { LayoutIcon(option) },
                    trailingIcon = {
                        if (checked) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                    },
                    onClick = {
                        expanded = false
                        if (!checked) onSelect(option.key)
                    }
                )
            }
        }
    }
}

@Composable
private fun LayoutIcon(layout: GalleryLayout) {
    when (layout) {
        GalleryLayout.EXTENDED -> Icon(Icons.Default.ViewDay, null)
        GalleryLayout.BRIEF -> Icon(Icons.Default.ViewList, null)
        else -> {
            val tint = LocalContentColor.current
            val columns = layout.columns
            Canvas(Modifier.size(20.dp)) {
                val gap = 1.5.dp.toPx()
                val cell = (size.width - gap * (columns - 1)) / columns
                for (row in 0 until columns) for (col in 0 until columns) {
                    drawRoundRect(
                        tint, Offset(col * (cell + gap), row * (cell + gap)),
                        Size(cell, cell), CornerRadius(cell * 0.15f)
                    )
                }
            }
        }
    }
}
