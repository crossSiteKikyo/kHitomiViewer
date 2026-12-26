package com.example.khitomiviewer.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import kotlinx.coroutines.CancellationException
import androidx.compose.material3.TextButton
import androidx.compose.material3.LinearProgressIndicator
import com.example.khitomiviewer.ui.tag.openOnlineSearch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import com.example.khitomiviewer.util.animatedImageLoader
import com.example.khitomiviewer.util.decodeThumbnail
import com.example.khitomiviewer.util.hitomiHeaders
import com.example.khitomiviewer.viewmodel.DialogViewModel
import com.example.khitomiviewer.viewmodel.HitomiViewModel
import com.example.khitomiviewer.viewmodel.activityTagViewModel

private const val PreviewLoadingRatio = 2f / 3f
private const val PreviewMinRatio = 1f / 2f

@Composable
fun TagList(
  navController: NavHostController,
  isTagDialogOpen: MutableState<Boolean>,
  status: Int, page: Long, order: String, move: (Long) -> Unit
) {
  // 전역 viewModel들
  val activity = LocalActivity.current as ComponentActivity
  val hitomiViewModel: HitomiViewModel = viewModel(activity)
  val tagViewModel = activityTagViewModel()
  val dialogViewModel: DialogViewModel = viewModel(activity)

  val tagKorean = LocalKoreanTags.current

  val isAvifFormat = LocalAvifThumbnails.current
  val context = LocalContext.current

  val flow = remember(status, page, order) {
    tagViewModel.library.tags(status, order, page, tagViewModel.pageSize)
  }
  val result by flow.collectAsState(null)
  val slice = result
  if (slice == null) {
    LinearProgressIndicator()
    return
  }
  LaunchedEffect(slice.pages) { tagViewModel.maxPage = slice.pages }
  Pagination(false, slice.page, slice.pages, move)
  val tagDtoList = slice.items

  if (tagDtoList.isEmpty())
    Text("결과가 없습니다", style = TextStyle(fontSize = 50.sp))
  else {
    // 태그마다 카드 만들기
    for (t in tagDtoList) key(t.name, t.likeStatus) {
      val isDislike = t.likeStatus == 0
      var isHide by remember { mutableStateOf(true) }
      val cardBorderColor: Color = when (t.likeStatus) {
        0 -> Color.Gray
        2 -> Color(0xFFCC00CC)
        else -> Color.Black
      }
      var textColor = Color.White
      var bgColor: Color = Color.Gray
      if (t.name.startsWith("artist:") || t.name.startsWith("group:") ||
        t.name.startsWith("parody:") || t.name.startsWith("character:")
      ) {
        bgColor = Color(0xFFCC9999 + 0x333333)
        textColor = Color(0xFFCC9999 - 0x666666)
      } else if (t.name.startsWith("male:"))
        bgColor = Color(0xFF0080FF)
      else if (t.name.startsWith("female:"))
        bgColor = Color(0xFFFF66B2)
      var name = t.name
      if (tagKorean && t.koreanName != null)
        name = t.koreanName
      Card(
        shape = RoundedCornerShape(5.dp),
        modifier = Modifier
          .fillMaxWidth()
          .padding(vertical = 7.dp)
          .combinedClickable(
            onClick = {
              openOnlineSearch(navController, t)
            },
            onLongClick = {
              dialogViewModel.setTag(t)
              isTagDialogOpen.value = true
            }
          ),
        border = BorderStroke(2.dp, cardBorderColor)
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier
            .fillMaxWidth()
            .background(color = bgColor)
        ) {
          Text(
            name, color = textColor, modifier = Modifier
              .padding(horizontal = 2.dp)
          )
          if (t.likeStatus == 2)
            Icon(Icons.Outlined.ThumbUp, null, tint = textColor)
          else if (t.likeStatus == 0)
            Icon(Icons.Outlined.Block, null, tint = textColor)
        }
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color = Color.Black)
        )
        if (isDislike && isHide) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(10.dp),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              Icons.Outlined.VisibilityOff,
              null,
              Modifier
                .size(40.dp)
                .clickable(onClick = { isHide = false })
            )
          }
        } else {
          var retry by remember { mutableStateOf(0) }
          val thumbs by produceState<List<String>?>(null, t.name, retry) {
            value = null
            value = try {
              tagViewModel.library.previews(t.name)
            } catch (e: CancellationException) {
              throw e
            } catch (_: Exception) {
              emptyList()
            }
          }
          val previews = thumbs
          if (previews != null && previews.isEmpty()) {
            TextButton(onClick = { retry++ }) { Text("미리보기 다시 시도") }
          } else Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
          ) {
            repeat(3) { index ->
              val cell = Modifier.weight(1f)
              if (previews == null) {
                Spacer(
                  cell.aspectRatio(PreviewLoadingRatio)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(1.dp, Color.Black)
                )
                return@repeat
              }
              val thumb = previews.getOrNull(index)
              if (thumb == null) {
                Spacer(cell)
                return@repeat
              }
              var ratio by remember(thumb) { mutableFloatStateOf(PreviewLoadingRatio) }
              SkeletonImage(
                model = ImageRequest.Builder(context)
                  .data(
                    decodeThumbnail(
                      thumb,
                      hitomiViewModel.mList,
                      hitomiViewModel.thumbChar2.value,
                      hitomiViewModel.thumbChar1.value,
                      isAvifFormat
                    )
                  )
                  .httpHeaders(hitomiHeaders).build(),
                contentDescription = "thumbnail",
                imageLoader = animatedImageLoader(context),
                contentScale = ContentScale.Fit,
                modifier = cell.aspectRatio(ratio).border(1.dp, Color.Black),
                onImageSize = { width, height ->
                  if (width > 0 && height > 0) {
                    ratio = (width.toFloat() / height).coerceAtLeast(PreviewMinRatio)
                  }
                },
              )
            }
          }
        }
      }
    }
  }
  Pagination(true, slice.page, slice.pages, move)
}
