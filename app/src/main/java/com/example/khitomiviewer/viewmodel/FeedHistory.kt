package com.example.khitomiviewer.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.khitomiviewer.repository.online.FeedMode
import com.example.khitomiviewer.repository.online.OnlineSearch
import com.example.khitomiviewer.repository.online.RankPeriod

// A search owns its tab positions. CursorPages already tracks each page within a tab.
internal class FeedSession(
    val search: OnlineSearch = OnlineSearch(),
    mode: FeedMode = FeedMode.LATEST,
    period: RankPeriod = RankPeriod.WEEK,
    private var homeMode: FeedMode = FeedMode.LATEST
) {
    var mode by mutableStateOf(mode)
        private set
    var period by mutableStateOf(period)
        private set
    private val key get() = FeedKey(mode, period.takeIf { mode == FeedMode.RANKING })
    val feeds = mutableStateMapOf(key to FeedState(key))
    val active get() = feeds.getValue(key)

    fun select(next: FeedMode, nextPeriod: RankPeriod) {
        if (next == FeedMode.RANKING) period = nextPeriod
        if (next != FeedMode.SUBSCRIPTIONS) homeMode = next
        mode = next
        feeds.getOrPut(key) { FeedState(key) }
    }

    fun selectHome() = select(homeMode, period)
    fun newSearch(query: OnlineSearch) = FeedSession(query, mode, period, homeMode)
    fun cancel() = feeds.values.forEach { it.cancel() }
}

internal class FeedHistory {
    private val sessions = mutableStateListOf(FeedSession())
    val current get() = sessions.last()
    val canGoBack get() = current.active.backPage != null || sessions.size > 1 ||
        current.mode == FeedMode.SUBSCRIPTIONS

    fun submit(query: OnlineSearch) {
        if (query == current.search) return
        current.cancel()
        sessions.add(current.newSearch(query))
    }

    fun back(returnToPage: (Int) -> Unit) {
        val page = current.active.backPage
        when {
            page != null -> returnToPage(page)
            sessions.size > 1 -> sessions.removeAt(sessions.lastIndex).cancel()
            current.mode == FeedMode.SUBSCRIPTIONS -> current.selectHome()
        }
    }

    // A filter change invalidates page boundaries in older searches too.
    fun resetFeeds(home: Boolean, subscriptions: Boolean) {
        if (!home && !subscriptions) return
        for (session in sessions) {
            for (key in session.feeds.keys.toList()) {
                val reset = if (key.mode == FeedMode.SUBSCRIPTIONS) subscriptions else home
                if (reset) {
                    session.feeds.getValue(key).cancel()
                    session.feeds[key] = FeedState(key)
                }
            }
        }
    }
}
