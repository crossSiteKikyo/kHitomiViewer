package com.example.khitomiviewer.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.ImageLoader
import coil3.request.ImageRequest

// 가로/세로 비율의 하한을 1:2로 두어 칸 너비의 두 배까지만 높이를 확보한다.
internal fun boundedThumbnailRatio(ratio: Float): Float = ratio.coerceAtLeast(0.5f)

@Composable
internal fun GalleryThumbnail(
    model: ImageRequest,
    imageLoader: ImageLoader,
    ratio: Float,
    modifier: Modifier
) {
    // Reserve the same bounds for the placeholder, the decoded image and errors.
    SkeletonImage(
        model = model,
        imageLoader = imageLoader,
        contentDescription = "thumbnail",
        modifier = modifier.aspectRatio(boundedThumbnailRatio(ratio)),
        contentScale = ContentScale.Fit,
    )
}
