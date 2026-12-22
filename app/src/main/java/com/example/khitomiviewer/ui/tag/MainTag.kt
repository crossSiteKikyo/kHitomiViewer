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

  var name = tag.name
  if (name.startsWith("parody:")) {
    if (tagKorean && tag.koreanName != null)
      name = tag.koreanName.replace("패러디:", "")
    else
      name = name.replace("parody:", "")
  } else if (name.startsWith("character:")) {
    name = name.replace("character:", "")
  } else if (name.startsWith("group:")) {
    name = name.replace("group:", "")
  } else if (name.startsWith("artist:")) {
    name = name.replace("artist:", "")
  }

  TagLabel(
    name, textColor, Modifier, tag, dialogViewModel,
    isTagDialogOpen, navController, isGalleryDetailDialogOpen, isGalleryDialogOpen
  )
}
