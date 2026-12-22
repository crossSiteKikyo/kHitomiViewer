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
  val tagKorean = LocalKoreanTags.current

  var name = tag.name
  var bgColor: Color = Color.Gray
  if (name.startsWith("male:")) {
    bgColor = Color(0xFF0080FF)
    name = if (tagKorean && tag.koreanName != null)
      tag.koreanName.replace("남성:", "")
    else name.replace("male:", "")
  } else if (name.startsWith("female:")) {
    bgColor = Color(0xFFFF66B2)
    name = if (tagKorean && tag.koreanName != null)
      tag.koreanName.replace("여성:", "")
    else name.replace("female:", "")
  } else {
    if (tagKorean && tag.koreanName != null)
      name = tag.koreanName
  }

  TagLabel(
    name, Color.White, Modifier.background(bgColor), tag, dialogViewModel,
    isTagDialogOpen, navController, isGalleryDetailDialogOpen, isGalleryDialogOpen
  )
}
