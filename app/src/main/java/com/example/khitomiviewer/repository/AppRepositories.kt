package com.example.khitomiviewer.repository

import android.content.Context
import com.example.khitomiviewer.PreferenceManager
import com.example.khitomiviewer.api.GithubApi
import com.example.khitomiviewer.api.HitomiApi
import com.example.khitomiviewer.repository.online.OnlineRepository
import com.example.khitomiviewer.repository.online.OnlineFeed
import com.example.khitomiviewer.room.DatabaseProvider
import com.example.khitomiviewer.room.KHitomiDatabase

class AppRepositories internal constructor(
    db: KHitomiDatabase,
    hitomiApi: HitomiApi,
    githubApi: GithubApi,
    val prefs: PreferenceManager,
    val online: OnlineRepository
) {
    val gallery = GalleryRepository(db)
    val onlineFeed = OnlineFeed(online, db, prefs)
    val tag = TagRepository(db)
    val hitomi = HitomiRepository(db, hitomiApi)
    val backup = BackupRepository(db)
    val github = GithubRepository(githubApi)
    val hitomiSync = HitomiSync(gallery, hitomi, prefs)

    companion object {
        @Volatile
        private var INSTANCE: AppRepositories? = null

        fun get(context: Context): AppRepositories {
            return INSTANCE ?: synchronized(this) {
                INSTANCE?.let { return@synchronized it }
                val appContext = context.applicationContext
                val api = HitomiApi()
                AppRepositories(
                    DatabaseProvider.getDatabase(appContext),
                    api,
                    GithubApi(),
                    PreferenceManager(appContext),
                    OnlineRepository(api.hitomiClient, appContext.cacheDir.resolve("online-v1"))
                ).also { INSTANCE = it }
            }
        }
    }
}
