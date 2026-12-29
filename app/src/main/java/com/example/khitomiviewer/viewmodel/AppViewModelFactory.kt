package com.example.khitomiviewer.viewmodel

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.khitomiviewer.repository.AppRepositories

class AppViewModelFactory(
  private val application: Application,
  private val repos: AppRepositories = AppRepositories.get(application)
) : ViewModelProvider.Factory {
  @Suppress("UNCHECKED_CAST")
  override fun <T : ViewModel> create(modelClass: Class<T>): T {
    val viewModel: ViewModel = when {
      modelClass == OnlineListViewModel::class.java -> OnlineListViewModel(repos.onlineFeed, repos.recentSearches)

      modelClass.isAssignableFrom(AppViewModel::class.java) ->
        AppViewModel(
          application,
          repos.github,
          repos.prefs
        )

      modelClass.isAssignableFrom(GalleryViewModel::class.java) ->
        GalleryViewModel(repos.users, repos.prefs, repos.library)

      modelClass.isAssignableFrom(HitomiViewModel::class.java) ->
        HitomiViewModel(repos.hitomi)

      modelClass.isAssignableFrom(ViewMangaViewModel::class.java) ->
        ViewMangaViewModel(repos.users, repos.online, repos.prefs)

      modelClass.isAssignableFrom(TagViewModel::class.java) ->
        TagViewModel(repos.library)

      modelClass.isAssignableFrom(DialogViewModel::class.java) ->
        DialogViewModel(repos.users, repos.library)

      modelClass.isAssignableFrom(DataExportImportViewModel::class.java) ->
        DataExportImportViewModel(repos.backup)

      else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
    return viewModel as T
  }
}
