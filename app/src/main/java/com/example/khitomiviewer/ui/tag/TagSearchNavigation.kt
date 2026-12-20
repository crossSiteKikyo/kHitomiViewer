package com.example.khitomiviewer.ui.tag

import androidx.navigation.NavHostController
import com.example.khitomiviewer.Screen
import com.example.khitomiviewer.room.entity.Tag

internal const val ONLINE_TAG = "onlineSearchTag"

fun navigateToTagSearch(navController: NavHostController, tag: Tag) {
  val entry = navController.currentBackStackEntry
  if (entry != null && entry.destination.route == Screen.Online.route) {
    entry.savedStateHandle[ONLINE_TAG] = arrayOf(tag.name, tag.koreanName.orEmpty())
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
