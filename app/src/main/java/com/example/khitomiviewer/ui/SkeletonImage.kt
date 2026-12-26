package com.example.khitomiviewer.ui

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.delay

@Composable
internal fun SkeletonImage(
    model: ImageRequest,
    imageLoader: ImageLoader,
    contentDescription: String,
    modifier: Modifier,
    contentScale: ContentScale,
    alignment: Alignment = Alignment.Center,
    onImageSize: (Int, Int) -> Unit = { _, _ -> },
) {
    var loading by remember(model.data) { mutableStateOf(false) }
    val pulse = remember(model.data) { Animatable(0f) }
    if (loading) {
        LaunchedEffect(pulse) {
            pulse.snapTo(0f)
            delay(300)
            pulse.animateTo(1f, infiniteRepeatable(tween(850), RepeatMode.Reverse))
        }
    }

    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    var failed by remember(model.data) { mutableStateOf(false) }
    if (failed) {
        Box(modifier.background(base), contentAlignment = Alignment.Center) {
            IconButton(onClick = { failed = false }) {
                Icon(
                    Icons.Outlined.Refresh,
                    contentDescription = "미리보기 다시 시도",
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }
    val tint = MaterialTheme.colorScheme.onSurface
    val skeleton = remember(base, tint, pulse) {
        object : Painter() {
            override val intrinsicSize = Size.Unspecified

            override fun DrawScope.onDraw() {
                drawRect(lerp(base, tint, 0.09f * pulse.value))
            }
        }
    }

    AsyncImage(
        model = model,
        imageLoader = imageLoader,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        alignment = alignment,
        placeholder = skeleton,
        onLoading = { loading = true },
        onSuccess = {
            loading = false
            val image = it.result.image
            onImageSize(image.width, image.height)
        },
        onError = {
            loading = false
            failed = true
            Log.i("섬네일 에러", it.toString())
        },
    )
}
