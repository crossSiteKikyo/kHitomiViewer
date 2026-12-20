package com.example.khitomiviewer.ui.tag

import androidx.navigation.NavHostController
import com.example.khitomiviewer.Screen
import com.example.khitomiviewer.room.entity.Tag

internal const val ONLINE_TAG = "onlineSearchTag"

fun openOnlineSearch(navController: NavHostController, tag: Tag) {
  navController.navigate(Screen.Online.route)
  navController.currentBackStackEntry?.savedStateHandle?.set(ONLINE_TAG, arrayOf(tag.name, tag.koreanName.orEmpty()))
}

fun navigateToTagSearch(navController: NavHostController, tag: Tag) {
  val entry = navController.currentBackStackEntry
  if (entry != null && entry.destination.route == Screen.Online.route) {
    entry.savedStateHandle[ONLINE_TAG] = arrayOf(tag.name, tag.koreanName.orEmpty())
    return
  }
  openOnlineSearch(navController, tag)
}
