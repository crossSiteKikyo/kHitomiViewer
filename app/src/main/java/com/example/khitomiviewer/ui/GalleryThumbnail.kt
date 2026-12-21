package com.example.khitomiviewer.ui

import android.util.Log
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.example.khitomiviewer.R

@Composable
internal fun GalleryThumbnail(
    model: ImageRequest,
    imageLoader: ImageLoader,
    ratio: Float,
    modifier: Modifier
) {
    // Reserve the same bounds for the placeholder, the decoded image and errors.
    AsyncImage(
        model = model,
        imageLoader = imageLoader,
        contentDescription = "thumbnail",
        modifier = modifier.aspectRatio(ratio),
        contentScale = ContentScale.Fit,
        placeholder = painterResource(R.drawable.loading),
        error = painterResource(R.drawable.errorimg),
        onError = { Log.i("섬네일 에러", it.toString()) }
    )
}
