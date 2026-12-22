package com.example.khitomiviewer.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.MutableState
import com.example.khitomiviewer.room.GalleryFullDto
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import com.example.khitomiviewer.util.animatedImageLoader
import com.example.khitomiviewer.util.decodeThumbnail
import com.example.khitomiviewer.util.hitomiHeaders
import com.example.khitomiviewer.viewmodel.DialogViewModel
import com.example.khitomiviewer.viewmodel.HitomiViewModel

@Composable
fun GalleryListGrid(
  isGalleryDialogOpen: MutableState<Boolean>,
  isGalleryDetailDialogOpen: MutableState<Boolean>,
  galleries: List<GalleryFullDto>,
  columns: Int
) {
  // 전역 viewModel들
  val activity = LocalActivity.current as ComponentActivity
  val hitomiViewModel: HitomiViewModel = viewModel(activity)
  val dialogViewModel: DialogViewModel = viewModel(activity)

  val isAvifFormat = LocalAvifThumbnails.current
  val chunkSize = columns
  val context = LocalContext.current

  if (galleries.isEmpty())
    Text("결과가 없습니다", style = TextStyle(fontSize = 50.sp))
  else {
    Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      galleries.chunked(chunkSize).forEach { rowItems ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(1.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          for (g in rowItems) {
            val isDislike = g.likeStatus == 0 || g.tags.any { it.likeStatus == 0 }
            var isHide by remember { mutableStateOf(true) }
            val cardBorderColor: Color = when (g.likeStatus) {
              0 -> Color.Gray
              2 -> Color(0xFFCC00CC)
              else -> Color.Black
            }
            Box(
              modifier = Modifier
                .weight(1f)
                .border(1.dp, cardBorderColor),
              contentAlignment = Alignment.Center
            ) {
              if (isDislike && isHide) {
                Icon(
                  Icons.Outlined.VisibilityOff,
                  null,
                  Modifier
                    .size(40.dp)
                    .clickable(onClick = { isHide = false })
                )
              } else {
                GalleryThumbnail(
                  model = ImageRequest.Builder(context)
                    .data(
                      decodeThumbnail(
                        g.thumb1,
                        hitomiViewModel.mList,
                        hitomiViewModel.thumbChar2.value,
                        hitomiViewModel.thumbChar1.value,
                        isAvifFormat
                      )
                    )
                    .diskCacheKey(g.thumb1).httpHeaders(hitomiHeaders)
                    .build(),
                  imageLoader = animatedImageLoader(context),
                  ratio = g.thumb1Ratio,
                  modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                      onClick = {
                        dialogViewModel.setGalleryDetail(g)
                        isGalleryDetailDialogOpen.value = true
                      },
                      onLongClick = {
                        dialogViewModel.setGallery(g)
                        isGalleryDialogOpen.value = true
                      }
                    ),
                )
              }
            }
          }
          if (rowItems.size < chunkSize) {
            for (i in 1..chunkSize - rowItems.size)
              Spacer(modifier = Modifier.weight(1f))
          }
        }
      }
    }
  }
}
