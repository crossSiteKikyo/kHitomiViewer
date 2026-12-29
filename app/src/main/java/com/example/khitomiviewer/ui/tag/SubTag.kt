package com.example.khitomiviewer.ui.tag

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavHostController
import com.example.khitomiviewer.room.entity.Tag
import com.example.khitomiviewer.ui.LocalKoreanTags
import com.example.khitomiviewer.viewmodel.DialogViewModel

@Composable
fun SubTag(
  tag: Tag,
  dialogViewModel: DialogViewModel,
  isTagDialogOpen: MutableState<Boolean>,
  navController: NavHostController,
  isGalleryDetailDialogOpen: MutableState<Boolean>? = null,
  isGalleryDialogOpen: MutableState<Boolean>? = null
) {
  val name = tag.galleryDisplayName(LocalKoreanTags.current)
  val bgColor = when {
    tag.name.startsWith("male:") -> Color(0xFF0080FF)
    tag.name.startsWith("female:") -> Color(0xFFFF66B2)
    else -> Color.Gray
  }

  TagLabel(
    name, Color.White, Modifier.background(bgColor), tag, dialogViewModel,
    isTagDialogOpen, navController, isGalleryDetailDialogOpen, isGalleryDialogOpen
  )
}
