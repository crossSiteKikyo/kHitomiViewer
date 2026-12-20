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
  val route = entry?.destination?.route.orEmpty()
  if (tag.tagId == 0L || listOf(Screen.MyGallery, Screen.DislikeGallery, Screen.Record).any {
      route == it.route
    }) {
    openOnlineSearch(navController, tag)
    return
  }
  val tagId = tag.tagId
  val isRank = entry?.destination?.route?.startsWith("RankScreen") == true
  if (isRank) {
    val period = entry?.arguments?.getString("period") ?: "week"
    navController.navigate(Screen.Rank.createRoute(1L, period, longArrayOf(tagId)))
  } else {
    navController.navigate(Screen.List.createRoute(1L, longArrayOf(tagId)))
  }
}
