package com.example.khitomiviewer.ui.tag

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.khitomiviewer.room.entity.Tag

@Composable
internal fun FilteredTag(
    tag: Tag,
    korean: Boolean,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val selected = onLongClick != null
    val (background, color) = when (tag.name.substringBefore(':', "")) {
        "artist", "group", "parody", "character" -> Color(0xFFFFCCCC) to Color(0xFF663333)
        "female" -> Color(0xFFFF66B2) to Color.White
        "male" -> Color(0xFF0080FF) to Color.White
        else -> Color.Gray to Color.White
    }
    val name = when {
        selected -> if (korean) tag.koreanName ?: tag.name else tag.name
        tag.koreanName == null -> tag.name
        korean -> "${tag.koreanName} (${tag.name})"
        else -> "${tag.name} (${tag.koreanName})"
    }
    val layout = if (selected) Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(6.dp)) else Modifier.fillMaxWidth()
    Row(
        layout.background(background)
            .combinedClickable(
                onClickLabel = if (selected) "검색 조건에서 삭제" else "검색 조건에 추가",
                onClick = onClick,
                onLongClickLabel = if (selected) "태그 상태 변경" else null,
                onLongClick = onLongClick
            )
            .heightIn(min = if (selected) 36.dp else 32.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(name, color = color, modifier = Modifier.weight(1f, fill = false))
        when (tag.likeStatus) {
            2 -> Icon(Icons.Outlined.ThumbUp, "좋아요", Modifier.size(16.dp), tint = color)
            0 -> Icon(Icons.Outlined.Block, "싫어요", Modifier.size(16.dp), tint = color)
        }
        if (selected) Icon(Icons.Default.Close, "${tag.name} 삭제", Modifier.size(16.dp), tint = color)
    }
}
