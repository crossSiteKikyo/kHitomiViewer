package com.example.khitomiviewer.repository

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import com.example.khitomiviewer.room.UserDatabase
import com.example.khitomiviewer.PreferenceManager
import com.example.khitomiviewer.api.GithubApi
import com.example.khitomiviewer.api.HitomiApi
import com.example.khitomiviewer.api.newHttpClient
import com.example.khitomiviewer.repository.online.OnlineRepository
import com.example.khitomiviewer.repository.online.OnlineFeed
import com.example.khitomiviewer.repository.online.OnlineLibrary
import com.example.khitomiviewer.repository.online.RecentSearches
import com.example.khitomiviewer.repository.online.TagDictionary

class AppRepositories internal constructor(
    context: Context,
    userDb: UserDatabase,
    hitomiApi: HitomiApi,
    githubApi: GithubApi,
    val prefs: PreferenceManager,
    val online: OnlineRepository
) {
    private val dictionary by lazy { TagDictionary.load(context.assets) }
    internal val recentSearches = RecentSearches(
        PreferenceDataStoreFactory.create { context.noBackupFilesDir.resolve("search.preferences_pb") }
    ) { dictionary.tag(it) }
    val users = UserStore(userDb, LegacyCatalog(context.getDatabasePath("khitomi-db")))
    val onlineFeed = OnlineFeed(online, { dictionary }, prefs, users)
    val library = OnlineLibrary(online, users) { names -> names.map { dictionary.tag(it) } }
    val hitomi = HitomiRepository(hitomiApi)
    val backup = BackupRepository(users)
    val github = GithubRepository(githubApi)

    companion object {
        @Volatile
        private var INSTANCE: AppRepositories? = null

        fun get(context: Context): AppRepositories {
            return INSTANCE ?: synchronized(this) {
                INSTANCE?.let { return@synchronized it }
                val appContext = context.applicationContext
                val client = newHttpClient()
                val api = HitomiApi(client)
                AppRepositories(
                    appContext,
                    Room.databaseBuilder(appContext, UserDatabase::class.java, "khitomi-user-db").build(),
                    api,
                    GithubApi(client),
                    PreferenceManager(appContext),
                    OnlineRepository(api, appContext.cacheDir.resolve("online-v1"))
                ).also { INSTANCE = it }
            }
        }
    }
}
