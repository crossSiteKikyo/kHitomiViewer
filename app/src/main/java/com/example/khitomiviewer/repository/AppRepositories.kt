package com.example.khitomiviewer.repository

import android.content.Context
import androidx.room.Room
import com.example.khitomiviewer.room.UserDatabase
import com.example.khitomiviewer.PreferenceManager
import com.example.khitomiviewer.api.GithubApi
import com.example.khitomiviewer.api.HitomiApi
import com.example.khitomiviewer.repository.online.OnlineRepository
import com.example.khitomiviewer.repository.online.OnlineFeed
import com.example.khitomiviewer.repository.online.OnlineLibrary
import com.example.khitomiviewer.room.DatabaseProvider
import com.example.khitomiviewer.room.KHitomiDatabase

class AppRepositories internal constructor(
    db: KHitomiDatabase,
    userDb: UserDatabase,
    hitomiApi: HitomiApi,
    githubApi: GithubApi,
    val prefs: PreferenceManager,
    val online: OnlineRepository
) {
    val users = UserStore(userDb, db)
    val gallery = GalleryRepository(db, users)
    val onlineFeed = OnlineFeed(online, db, prefs, users)
    val library = OnlineLibrary(online, users) { names -> db.tagDao().byNames(names) }
    val tag = TagRepository(db, users)
    val hitomi = HitomiRepository(db, hitomiApi, users)
    val backup = BackupRepository(users, gallery::clearMatchSetCache)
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
                    Room.databaseBuilder(appContext, UserDatabase::class.java, "khitomi-user-db").build(),
                    api,
                    GithubApi(),
                    PreferenceManager(appContext),
                    OnlineRepository(api.hitomiClient, appContext.cacheDir.resolve("online-v1"))
                ).also { INSTANCE = it }
            }
        }
    }
}
