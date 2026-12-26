package com.example.khitomiviewer.ui

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.res.painterResource
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.khitomiviewer.R
import kotlinx.coroutines.delay

@Composable
internal fun SkeletonImage(
    model: ImageRequest,
    imageLoader: ImageLoader,
    contentDescription: String,
    modifier: Modifier,
    contentScale: ContentScale,
    alignment: Alignment = Alignment.Center,
) {
    val request = remember(model) { model.newBuilder().crossfade(180).build() }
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
    val tint = MaterialTheme.colorScheme.onSurface
    val skeleton = remember(base, tint, pulse, contentScale) {
        object : Painter() {
            // Tag previews use the placeholder's aspect ratio until Coil knows the image size.
            override val intrinsicSize =
                if (contentScale == ContentScale.Crop) Size(400f, 300f) else Size.Unspecified

            override fun DrawScope.onDraw() {
                drawRect(lerp(base, tint, 0.09f * pulse.value))
            }
        }
    }

    AsyncImage(
        model = request,
        imageLoader = imageLoader,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        alignment = alignment,
        placeholder = skeleton,
        error = painterResource(R.drawable.errorimg),
        onLoading = { loading = true },
        onSuccess = { loading = false },
        onError = {
            loading = false
            Log.i("섬네일 에러", it.toString())
        },
    )
}
