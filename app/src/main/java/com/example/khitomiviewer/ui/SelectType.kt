package com.example.khitomiviewer.ui

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.example.khitomiviewer.repository.online.onlineTypes
import com.example.khitomiviewer.viewmodel.activityGalleryViewModel

private val typeColors = mapOf(
    "doujinshi" to (Color(0xFFFFCCCC) to Color(0xFF663333)),
    "manga" to (Color(0xFFFFCCFF) to Color(0xFF663366)),
    "artistcg" to (Color(0xFFCCFFFF) to Color(0xFF336666)),
    "gamecg" to (Color(0xFFCCCCFF) to Color(0xFF333366)),
    "imageset" to (Color(0xFFCCCCCC) to Color(0xFF333333))
)

@Composable
internal fun SelectType() {
    val model = activityGalleryViewModel()
    val context = LocalContext.current
    var nextToastAt by remember { mutableLongStateOf(0L) }
    val enabled by model.showTypeIdList.collectAsState()
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    val horizontalPadding = 4.dp
    val paddingPx = with(LocalDensity.current) { 2 * horizontalPadding.roundToPx() }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        for ((name, id) in onlineTypes) {
            val selected = id in enabled
            val (background, content) = typeColors.getValue(name)
            // 글자 수가 같아도 실제 폭이 달라 각 버튼의 텍스트와 여백을 기준으로 남는 폭을 나눈다.
            val width = measurer.measure(name, style).size.width + paddingPx
            Box(
                Modifier.weight(width.toFloat())
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (selected) background else scheme.surfaceVariant)
                    .toggleable(selected, role = Role.Checkbox) { checked ->
                        model.typeOnOff(id, checked) {
                            val now = SystemClock.elapsedRealtime()
                            if (now >= nextToastAt) {
                                nextToastAt = now + 2_000L
                                Toast.makeText(context, "타입을 하나 이상 선택해 주세요", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .padding(horizontal = horizontalPadding, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    name, style = style,
                    color = if (selected) content else scheme.onSurfaceVariant
                )
            }
        }
    }
}
