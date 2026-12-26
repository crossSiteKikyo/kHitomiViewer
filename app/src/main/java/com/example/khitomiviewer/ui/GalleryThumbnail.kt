package com.example.khitomiviewer.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.ImageLoader
import coil3.request.ImageRequest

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
        modifier = modifier.aspectRatio(ratio),
        contentScale = ContentScale.Fit,
    )
}
