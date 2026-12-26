package com.example.khitomiviewer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.khitomiviewer.MangaViewMode

@Composable
internal fun UISelectDialog(
    current: MangaViewMode,
    onSelect: (MangaViewMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        title = { Text("만화보기 UI 선택") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                for (mode in MangaViewMode.entries) {
                    val selected = current == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .selectable(selected, role = Role.RadioButton) {
                                if (!selected) onSelect(mode)
                                onDismiss()
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Column(Modifier.padding(start = 12.dp)) {
                            val label = when (mode) {
                                MangaViewMode.SCROLL -> "스크롤"
                                MangaViewMode.LEFT_TO_RIGHT -> "가로 스와이프 (좌 → 우)"
                                MangaViewMode.RIGHT_TO_LEFT -> "가로 스와이프 (우 → 좌)"
                                MangaViewMode.VERTICAL -> "상하 스와이프"
                            }
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                            mode.rtl?.let { rtl ->
                                Text(
                                    if (rtl) "왼쪽을 탭하면 다음 페이지" else "오른쪽을 탭하면 다음 페이지",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    )
}
