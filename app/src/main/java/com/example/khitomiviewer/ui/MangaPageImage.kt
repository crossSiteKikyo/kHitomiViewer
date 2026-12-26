package com.example.khitomiviewer.ui

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.network.HttpException
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.size.Precision
import com.example.khitomiviewer.util.hitomiHeaders
import kotlinx.coroutines.delay

private enum class PageStatus { Loading, Ready, Retry503, Failed }

@Composable
internal fun BoxScope.MangaPageImage(
  hash: String,
  url: String,
  imageLoader: ImageLoader,
  modifier: Modifier,
  contentScale: ContentScale,
  onImageSize: (Size) -> Unit
) {
  var retryCount by remember(hash) { mutableIntStateOf(0) }
  var status by remember(hash, url, retryCount) { mutableStateOf(PageStatus.Loading) }
  val context = LocalContext.current
  val request = remember(context, hash, url, retryCount, contentScale) {
    ImageRequest.Builder(context)
      .data("$url?retry=$retryCount")
      .httpHeaders(hitomiHeaders)
      .memoryCacheKey(hash)
      .diskCacheKey(hash)
      .apply { if (contentScale == ContentScale.FillWidth) precision(Precision.INEXACT) }
      .build()
  }
  AsyncImage(
    model = request,
    imageLoader = imageLoader,
    contentDescription = "img",
    contentScale = contentScale,
    modifier = modifier,
    onError = {
      val cause = it.result.throwable
      status = if ((cause as? HttpException)?.response?.code == 503) {
        PageStatus.Retry503
      } else {
        PageStatus.Failed
      }
      Log.i("이미지 로드 에러", cause.toString())
    },
    onSuccess = {
      status = PageStatus.Ready
      onImageSize(it.painter.intrinsicSize)
    }
  )
  if (status == PageStatus.Retry503) {
    LaunchedEffect(hash, url, retryCount) {
      delay(50)
      retryCount++
    }
  }
  when (status) {
    PageStatus.Loading, PageStatus.Retry503 ->
      CircularProgressIndicator(Modifier.align(Alignment.Center))
    PageStatus.Ready -> Unit
    PageStatus.Failed -> Column(
      modifier = Modifier.align(Alignment.Center),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Icon(
        Icons.Outlined.BrokenImage, null, Modifier.size(48.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant
      )
      Text("이미지를 불러오지 못했습니다")
      Button(onClick = { retryCount++ }) {
        Icon(Icons.Outlined.Refresh, null, Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Text("다시 시도")
      }
    }
  }
}
