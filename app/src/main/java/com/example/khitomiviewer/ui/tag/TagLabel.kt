package com.example.khitomiviewer.ui.tag

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.example.khitomiviewer.room.entity.Tag
import com.example.khitomiviewer.viewmodel.DialogViewModel

private val labelPadding = Modifier.padding(horizontal = 2.dp)

@Composable
internal inline fun TagLabel(
  name: String,
  textColor: Color,
  modifier: Modifier,
  tag: Tag,
  dialogViewModel: DialogViewModel,
  isTagDialogOpen: MutableState<Boolean>,
  navController: NavHostController,
  isGalleryDetailDialogOpen: MutableState<Boolean>?,
  isGalleryDialogOpen: MutableState<Boolean>?
) {
  val clickable = modifier.combinedClickable(
    onClick = {
      navigateToTagSearch(navController, tag)
      isGalleryDetailDialogOpen?.value = false
      isGalleryDialogOpen?.value = false
    },
    onLongClick = {
      dialogViewModel.setTag(tag)
      isTagDialogOpen.value = true
    }
  )
  // 기본 태그는 아이콘이 없어 별도 Row 없이 텍스트에 클릭 영역과 여백을 적용한다.
  if (tag.likeStatus == 0 || tag.likeStatus == 2) {
    Row(modifier = clickable) {
      Text(name, color = textColor, modifier = labelPadding)
      val icon = if (tag.likeStatus == 2) Icons.Outlined.ThumbUp else Icons.Outlined.Block
      Icon(icon, null, tint = textColor)
    }
  } else {
    Text(name, color = textColor, modifier = clickable.then(labelPadding))
  }
}
