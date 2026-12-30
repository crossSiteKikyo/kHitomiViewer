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
import com.example.khitomiviewer.repository.online.RecentSearches
import com.example.khitomiviewer.room.entity.Tag
import com.example.khitomiviewer.room.GalleryFullDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

internal data class FeedKey(val mode: FeedMode, val period: RankPeriod? = null)

private const val FIRST_BATCH_SIZE = 25

internal class FeedState(val key: FeedKey) {
    var rows by mutableStateOf(emptyList<GalleryFullDto>())
    var loading by mutableStateOf(false)
    var refreshing by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var end by mutableStateOf(false)
    var failedTags by mutableStateOf(0)
    var page by mutableStateOf<FeedIndex?>(null)
    val ready get() = page != null
    var cursor = 0
    var manualNext = false
    var failedRefresh = false
    var request: Job? = null
    var scroll by mutableStateOf(FeedScroll())
    var pages by mutableStateOf<CursorPages<GalleryFullDto>?>(null)
    var pageNumber by mutableStateOf(1)
    var backPage by mutableStateOf<Int?>(null)
    var pendingPage = 1
    var restorePageScroll = false

    fun cancel() {
        request?.cancel()
        request = null
        pages?.cancelPrefetch()
        loading = false
        refreshing = false
    }
}

class OnlineListViewModel internal constructor(
    private val feed: OnlineFeed,
    private val recent: RecentSearches
) : ViewModel() {
    internal val recentSearches = recent.entries
    internal val favoriteSearches = recent.favorites
    private val history = FeedHistory()
    val mode get() = history.current.mode
    val period get() = history.current.period
    val search get() = history.current.search
    internal val active get() = history.current.active
    internal val canGoBack get() = history.canGoBack
    var likedCount by mutableStateOf(0)
        private set

    fun selectHome() {
        if (mode != FeedMode.SUBSCRIPTIONS) return
        if (paged) active.cancel()
        history.current.selectHome()
        resumeFeed()
    }

    fun select(next: FeedMode, nextPeriod: RankPeriod = period) {
        if (mode == next && period == nextPeriod) return
        if (paged) active.cancel()
        history.current.select(next, nextPeriod)
        resumeFeed()
    }

    suspend fun remoteSuggestions(keyword: String) = feed.remoteSuggestions(keyword)

    suspend fun suggestions(keyword: String, selected: List<Tag>): List<Tag> {
        val saved = preferences?.tags.orEmpty()
        val extra = active.rows.asSequence().flatMap { it.tags }.map { it.name } + saved.keys
        return feed.suggestions(keyword, selected, extra).map { tag ->
            saved[tag.name]?.copy(koreanName = tag.koreanName) ?: tag
        }
    }

    internal fun removeRecentSearch(query: OnlineSearch, onFailure: () -> Unit) {
        updateSearches(onFailure) { recent.remove(query) }
    }

    internal fun clearRecentSearches(onFailure: () -> Unit) {
        updateSearches(onFailure) { recent.clear() }
    }

    internal fun setFavoriteSearch(query: OnlineSearch, enabled: Boolean, onFailure: () -> Unit) {
        updateSearches(onFailure) { recent.setFavorite(query, enabled) }
    }

    private fun updateSearches(onFailure: () -> Unit, update: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                update()
            } catch (_: IOException) {
                onFailure()
            }
        }
    }

    fun submit(next: OnlineSearch) {
        viewModelScope.launch {
            try {
                recent.record(next)
            } catch (_: IOException) {
                // 기록 저장 실패가 검색 실행에 영향을 주지 않도록 한다.
            }
        }
        if (next == search) return
        history.submit(next)
        resumeFeed()
    }

    fun goBack() {
        if (!canGoBack) return
        if (paged) active.cancel()
        val before = history.current
        history.back { navigate(it, restoreScroll = true) }
        if (history.current !== before) updateVisibleRows()
        resumeFeed()
    }

    private fun updateVisibleRows() {
        val prefs = preferences ?: return
        for ((key, state) in history.current.feeds) {
            val current = prefs.forMode(key.mode)
            state.rows = state.rows.mapNotNull(current::applyTo)
        }
    }

    private fun resumeFeed() {
        val state = active
        if (paused || state.loading || state.error != null) return
        if (!state.ready) state.load(replace = true)
        else if (paged) state.prefetchNextPage()
        else if (state.rows.size < 20) prefetch()
    }

    private fun FeedState.prefetchNextPage(refresh: Boolean = false) {
        if (paused || this !== active || end) return
        val pager = pages ?: return
        val index = page ?: return
        val prefs = preferences?.forMode(key.mode) ?: return
        val query = search
        pager.prefetchNext(
            viewModelScope, key.mode.batchSize(initial = false), feed::nextPage,
            onEnd = { end = true }
        ) { ids -> feed.batch(ids, prefs, refresh = false, search = query) }
        pager.refineTotal(viewModelScope) { feed.estimate(index, prefs, refresh) }
    }

    private var preferences by mutableStateOf<FeedPreferences?>(null)
    internal val paged get() = preferences?.onlinePageSize != null

    fun currentTag(tag: Tag): Tag {
        val saved = preferences?.tags?.get(tag.name) ?: return Tag(tag.name, tag.koreanName)
        return saved.copy(koreanName = tag.koreanName ?: saved.koreanName)
    }
    private var watcher: Job? = null
    private var paused = true

    fun start() {
        paused = false
        if (watcher?.isActive == true) return
        watcher = viewModelScope.launch {
            try {
                feed.preferences.collect { next ->
                    val old = preferences
                    preferences = next
                    likedCount = next.liked.size
                    if (old != null && old != next) {
                        val pagingChanged = old.onlinePageSize != next.onlinePageSize
                        // New exclusions change the page boundaries, even for cached pages.
                        val resetAll = pagingChanged || old.types != next.types
                        val resetHome = resetAll ||
                            old.tags.any { (name, tag) -> tag.likeStatus == 0 && next.tags[name]?.likeStatus != 0 } ||
                            old.galleries.any { (id, g) -> g.likeStatus == 0 && next.acceptsGallery(id) } ||
                            search.names.any { old.tags[it]?.likeStatus != 0 && next.tags[it]?.likeStatus == 0 } ||
                            (paged && (next.tags.any { (name, tag) ->
                                tag.likeStatus == 0 && old.tags[name]?.likeStatus != 0
                            } || next.galleries.any { (id, g) -> g.likeStatus == 0 && old.acceptsGallery(id) }))
                        val resetSubscriptions = resetAll || old.liked != next.liked
                        history.resetFeeds(resetHome, resetSubscriptions)
                        updateVisibleRows()
                    }
                    resumeFeed()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                active.error = "선호 설정을 읽지 못했습니다."
            }
        }
    }

    fun stop() {
        paused = true
        watcher?.cancel()
        history.current.cancel()
    }

    fun refresh() {
        if (!active.refreshing) active.load(replace = true, force = true)
    }

    fun retrySubscriptions() = active.load(replace = true)

    fun retry() {
        val state = active
        if (watcher?.isActive != true) {
            state.error = null
            start()
        } else if (state.failedRefresh) refresh()
        else if (paged) state.load(replace = !state.ready, destination = state.pendingPage,
            restoreScroll = state.restorePageScroll)
        else state.load(replace = !state.ready)
    }

    fun firstPage() = navigate(1)
    fun lastPage() {
        val pager = active.pages ?: return
        if (!pager.calculating && !active.end) navigate(LAST_PAGE)
    }

    fun goToPage(number: Int) {
        val pager = active.pages ?: return
        if (!pager.calculating && number in 1..pager.totalPages) navigate(number)
    }
    fun previousPage() = navigate(active.pageNumber - 1, restoreScroll = true)
    fun nextPage() = navigate(active.pageNumber + 1)

    private fun navigate(destination: Int, restoreScroll: Boolean = false) {
        val state = active
        if (!paged || !state.ready || state.loading || destination < 1 || destination == state.pageNumber) return
        if (destination > state.pageNumber && state.end) return
        state.load(destination = destination, restoreScroll = restoreScroll)
    }

    fun prefetch() {
        if (!active.manualNext) more()
    }

    fun more() {
        val state = active
        if (!paged && !paused && state.ready && !state.loading && !state.end && state.error == null) state.load()
    }

    private fun FeedState.load(
        replace: Boolean = false, force: Boolean = false,
        destination: Int = 1, restoreScroll: Boolean = false
    ) {
        if (paused) return
        // A different tab may be visible by the time this request completes.
        val target = key.mode
        val prefs = preferences?.forMode(target) ?: return
        val query = search
        request?.cancel()
        if (replace) pages?.cancelPrefetch()
        pendingPage = destination
        restorePageScroll = restoreScroll
        loading = true
        refreshing = force
        error = null
        request = viewModelScope.launch {
            try {
                val result = when {
                    !replace -> null
                    prefs.types.isEmpty() || (!prefs.subscription && query.names.any { prefs.tags[it]?.likeStatus == 0 }) ->
                        FeedIndex(intArrayOf())
                    else -> feed.index(target, key.period ?: RankPeriod.WEEK, query, prefs, force)
                }
                var index = result ?: page ?: return@launch
                val pageSize = prefs.onlinePageSize
                if (pageSize != null) {
                    val showPreview = replace && !ready && rows.isEmpty()
                    val pager = if (replace) CursorPages<GalleryFullDto>(
                        index, pageSize, FIRST_BATCH_SIZE, if (showPreview) scroll else FeedScroll()
                    ) else checkNotNull(pages)
                    val loaded = pager.move(
                        destination, target.batchSize(initial = false), feed::nextPage, restoreScroll,
                        onPreview = if (!showPreview) null else { partial ->
                            val current = preferences?.forMode(target)
                            if (current != null) rows = partial.mapNotNull(current::applyTo)
                        },
                        jumpIds = { range, offset, estimate -> feed.jumpIds(range, offset, prefs, estimate) }
                    ) { ids -> feed.batch(ids, prefs, force, query) }
                    if (loaded != null) {
                        val current = preferences?.forMode(target) ?: return@launch
                        rows = loaded.mapNotNull(current::applyTo)
                        pages = pager
                        page = index
                        failedTags = index.failedTags
                        pageNumber = pager.number
                        backPage = pager.backPage
                        scroll = pager.scroll
                    }
                    end = pager.end
                    prefetchNextPage(refresh = force)
                    return@launch
                }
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
                    val count = minOf(target.batchSize(initial = reset), remaining, index.ids.size - position)
                    val until = position + count
                    val batch = feed.batch(index.ids.copyOfRange(position, until), prefs, force, query)
                    ensureActive()
                    page = index
                    if (reset) {
                        failedTags = result?.failedTags ?: 0
                        rows = emptyList()
                        reset = false
                    }
                    val current = preferences?.forMode(target) ?: return@launch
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
                failedRefresh = force || e is IndexChanged || (replace && ready && paged)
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
