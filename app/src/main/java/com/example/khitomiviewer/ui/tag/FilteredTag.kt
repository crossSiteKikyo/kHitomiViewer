package com.example.khitomiviewer.ui.tag

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.khitomiviewer.room.entity.Tag

@Composable
internal fun FilteredTag(
    tag: Tag,
    korean: Boolean,
    singleLine: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    onAdd: (() -> Unit)? = null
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
    val layout = when {
        !selected -> Modifier.fillMaxWidth()
        singleLine -> Modifier.clip(RoundedCornerShape(6.dp))
        else -> Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(6.dp))
    }
    val interaction = when {
        onAdd != null -> Modifier.clickable(onClickLabel = "검색 조건에 추가", onClick = onAdd)
        onLongClick != null -> Modifier.testTag("selected:${tag.name}")
            .pointerInput(tag) { detectTapGestures(onLongPress = { onLongClick() }) }
            .semantics(mergeDescendants = true) {
                onLongClick("태그 상태 변경") { onLongClick.invoke(); true }
            }
        else -> Modifier
    }
    Row(
        layout.background(background).then(interaction)
            .heightIn(min = if (selected) 36.dp else 32.dp)
            .padding(start = 6.dp, end = if (onRemove == null) 6.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 가로 스크롤 영역에서는 남은 너비가 정해지지 않으므로 글자 크기대로 측정한다.
        Text(
            name,
            color = color,
            modifier = if (singleLine) Modifier else Modifier.weight(1f, fill = false),
            softWrap = !singleLine,
            maxLines = if (singleLine) 1 else Int.MAX_VALUE
        )
        when (tag.likeStatus) {
            2 -> Icon(Icons.Outlined.ThumbUp, "좋아요", Modifier.size(16.dp), tint = color)
            0 -> Icon(Icons.Outlined.Block, "싫어요", Modifier.size(16.dp), tint = color)
        }
        if (onRemove != null) {
            Box(
                Modifier.size(36.dp).clickable(role = Role.Button, onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Close, "${tag.name} 삭제", Modifier.size(18.dp), tint = color)
            }
        }
    }
}
