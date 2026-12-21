package com.example.khitomiviewer.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.khitomiviewer.repository.online.FeedPreferences
import com.example.khitomiviewer.repository.online.FeedIndex
import com.example.khitomiviewer.repository.online.FeedMode
import com.example.khitomiviewer.repository.online.IndexChanged
import com.example.khitomiviewer.repository.online.RankPeriod
import com.example.khitomiviewer.repository.online.SubscriptionUnavailable
import com.example.khitomiviewer.repository.online.OnlineFeed
import com.example.khitomiviewer.repository.online.OnlineHttpException
import com.example.khitomiviewer.repository.online.OnlineSearch
import com.example.khitomiviewer.room.entity.Tag
import com.example.khitomiviewer.room.GalleryFullDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class OnlineListViewModel(private val feed: OnlineFeed) : ViewModel() {
    var mode by mutableStateOf(FeedMode.LATEST)
        private set
    var period by mutableStateOf(RankPeriod.WEEK)
        private set
    var failedTags by mutableStateOf(0)
        private set
    var likedCount by mutableStateOf(0)
        private set

    fun select(next: FeedMode, nextPeriod: RankPeriod = period) {
        if (mode == next && period == nextPeriod) return
        mode = next
        period = nextPeriod
        restart()
    }

    var search by mutableStateOf(OnlineSearch())
        private set

    suspend fun remoteSuggestions(keyword: String) = feed.remoteSuggestions(keyword)

    suspend fun suggestions(keyword: String, selected: List<Tag>): List<Tag> {
        val excluded = selected.map { it.name }.toSet()
        val local = feed.suggestions(keyword, selected)
        val extra = rows.asSequence().flatMap { it.tags } + preferences?.tags.orEmpty().values
        val annotated = local.map { tag ->
            preferences?.tags?.get(tag.name)?.copy(koreanName = tag.koreanName) ?: tag
        }
        return (annotated.asSequence() + extra.filter { it.name.contains(keyword, ignoreCase = true) })
            .filter { it.name !in excluded }.distinctBy { it.name }.take(15).toList()
    }

    fun submit(next: OnlineSearch) {
        if (next == search) return
        search = next
        restart()
    }

    private fun restart() {
        request?.cancel()
        failedTags = 0
        page = null
        rows = emptyList()
        end = false
        cursor = 0
        manualNext = false
        failedRefresh = false
        load(replace = true)
    }

    var rows by mutableStateOf(emptyList<GalleryFullDto>())
        private set
    var loading by mutableStateOf(false)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var end by mutableStateOf(false)
        private set

    private var preferences by mutableStateOf<FeedPreferences?>(null)

    fun currentTag(tag: Tag): Tag {
        val saved = preferences?.tags?.get(tag.name) ?: return Tag(tag.name, tag.koreanName)
        return saved.copy(koreanName = tag.koreanName ?: saved.koreanName)
    }
    private var page: FeedIndex? by mutableStateOf(null)
    val ready get() = page != null
    private var cursor = 0
    private var request: Job? = null
    private var watcher: Job? = null
    private var failedRefresh = false
    private var paused = true
    private var manualNext = false

    fun start() {
        paused = false
        if (watcher?.isActive == true) return
        watcher = viewModelScope.launch {
            try {
                feed.preferences.collect { next ->
                    val old = preferences?.forMode(mode)
                    preferences = next
                    likedCount = next.liked.size
                    val current = next.forMode(mode)
                    if (old?.types != current.types || page == null ||
                        (current.subscription && old.liked != current.liked) ||
                        (!current.subscription && search.names.any {
                            (old.tags[it]?.likeStatus == 0) != (next.tags[it]?.likeStatus == 0)
                        })
                    ) {
                        restart()
                        return@collect
                    }
                    rows = rows.mapNotNull(current::applyTo)
                    if (rows.size < 20 && !end && error == null && !manualNext) {
                        more()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "선호 설정을 읽지 못했습니다."
            }
        }
    }

    fun stop() {
        paused = true
        watcher?.cancel()
        request?.cancel()
        loading = false
        refreshing = false
    }

    fun refresh() = load(replace = true, force = true)

    fun retrySubscriptions() = load(replace = true)

    fun retry() {
        if (watcher?.isActive != true) {
            error = null
            start()
        } else if (failedRefresh) refresh() else load(replace = page == null)
    }

    fun prefetch() {
        if (!manualNext) more()
    }

    fun more() {
        if (!paused && !loading && !end && error == null) load()
    }

    private fun load(replace: Boolean = false, force: Boolean = false) {
        if (paused) return
        val prefs = preferences?.forMode(mode) ?: return
        val query = search
        request?.cancel()
        loading = true
        refreshing = force
        error = null
        request = viewModelScope.launch {
            try {
                val result = when {
                    !replace -> null
                    prefs.types.isEmpty() || (!prefs.subscription && query.names.any { prefs.tags[it]?.likeStatus == 0 }) ->
                        FeedIndex(intArrayOf())
                    else -> feed.index(mode, period, query, prefs, force)
                }
                var index = result ?: page ?: return@launch
                var position = if (replace) 0 else cursor
                var reset = replace
                var added = 0
                // Bound automatic scanning when the user excludes almost every result.
                var remaining = 80
                do {
                    while (position == index.ids.size && index.next != null) {
                        index = feed.nextPage(checkNotNull(index.next))
                        position = 0
                    }
                    val count = minOf(mode.batchSize(initial = reset), remaining, index.ids.size - position)
                    val until = position + count
                    val batch = feed.batch(index.ids.copyOfRange(position, until), prefs, force, query)
                    ensureActive()
                    page = index
                    if (reset) {
                        failedTags = result?.failedTags ?: 0
                        rows = emptyList()
                        reset = false
                    }
                    val current = preferences?.forMode(mode) ?: return@launch
                    val visible = batch.mapNotNull(current::applyTo)
                    rows = rows + visible
                    added += visible.size
                    cursor = until
                    position = until
                    remaining -= count
                    end = (position == index.ids.size && index.next == null) || prefs.types.isEmpty()
                } while (!end && remaining > 0 && added < 20)
                manualNext = added < 20 && !end
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                failedRefresh = force || e is IndexChanged
                error = if (e is IndexChanged) "목록이 변경됐습니다. 다시 시도하면 최신순으로 새로고침합니다."
                else if (e is SubscriptionUnavailable) "구독 태그를 모두 불러오지 못했습니다."
                else when ((e as? OnlineHttpException)?.status) {
                    429 -> "요청이 많습니다. 잠시 후 다시 시도하세요."
                    404, 410 -> "한국어 목록 인덱스를 찾지 못했습니다."
                    else -> "온라인 목록을 불러오지 못했습니다."
                }
            } finally {
                if (isActive) {
                    loading = false
                    refreshing = false
                }
            }
        }
    }
}
