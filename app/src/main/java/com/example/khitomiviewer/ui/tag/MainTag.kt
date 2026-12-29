package com.example.khitomiviewer.ui.tag

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavHostController
import com.example.khitomiviewer.room.entity.Tag
import com.example.khitomiviewer.ui.LocalKoreanTags
import com.example.khitomiviewer.viewmodel.DialogViewModel

@Composable
fun MainTag(
  tag: Tag,
  textColor: Color,
  dialogViewModel: DialogViewModel,
  isTagDialogOpen: MutableState<Boolean>,
  navController: NavHostController,
  isGalleryDetailDialogOpen: MutableState<Boolean>? = null,
  isGalleryDialogOpen: MutableState<Boolean>? = null
) {
  val tagKorean = LocalKoreanTags.current

  val name = when (tag.name.substringBefore(':', "")) {
    "parody", "character" -> {
      val label = if (tagKorean) tag.koreanName ?: tag.name else tag.name
      label.substringAfter(':')
    }
    "group", "artist" -> tag.name.substringAfter(':')
    else -> tag.name
  }

  TagLabel(
    name, textColor, Modifier, tag, dialogViewModel,
    isTagDialogOpen, navController, isGalleryDetailDialogOpen, isGalleryDialogOpen
  )
}
