package com.example.khitomiviewer

import android.app.Application
import com.example.khitomiviewer.repository.AppRepositories
import com.example.khitomiviewer.work.CrawlScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class KHitomiViewerApp : Application() {
  override fun onCreate() {
    super.onCreate()
    val repos = AppRepositories.get(this)
    repos.hitomi.prefetchPopularGids()
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
      try {
        repos.users.reconcile()
      } catch (e: Exception) {
        android.util.Log.e("UserStore", "사용자 데이터 초기화 실패. 자동 수집을 보류합니다.", e)
        return@launch
      }
      repos.hitomiSync.start()
      CrawlScheduler.applyFromPrefs(this@KHitomiViewerApp, repos.prefs)
    }
  }
}
