package com.example.khitomiviewer.repository.online

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue

enum class FeedMode(val label: String) {
    LATEST("최신순"), SUBSCRIPTIONS("구독"), RANKING("랭킹");

    internal fun batchSize(initial: Boolean): Int = when {
        this == LATEST -> 25
        initial -> 6
        else -> 20
    }
}

enum class RankPeriod(val key: String, val label: String) {
    TODAY("today", "일간"), WEEK("week", "주간"), MONTH("month", "월간"), YEAR("year", "연간")
}

internal data class FeedIndex(val ids: IntArray, val failedTags: Int = 0, val next: KoreanCursor? = null)

internal class SubscriptionUnavailable : IOException("No subscription index available")

internal suspend fun OnlineRepository.feedIndex(
    mode: FeedMode, period: RankPeriod, search: OnlineSearch, liked: Set<String>, refresh: Boolean,
    types: Set<String> = onlineTypes.keys
): FeedIndex = withContext(Dispatchers.Default) {
    if (types.isEmpty()) return@withContext FeedIndex(intArrayOf())
    if (mode == FeedMode.SUBSCRIPTIONS && liked.isEmpty()) return@withContext FeedIndex(intArrayOf())

    // 번호 검색은 한국어 인덱스에 없는 작품도 상세 정보에서 타입을 확인한다.
    val filterTypes = types != onlineTypes.keys && search.gid == null
    if (mode == FeedMode.LATEST && !search.hasIndexFilter) {
        if (!filterTypes) return@withContext latestPage(null, refresh)
        if (types.size == 1) {
            return@withContext FeedIndex(tagIds("type:${types.single()}", refresh).distinct().toIntArray())
        }
    }
    val typeFilter = if (!filterTypes) null else async {
        val indexes = types.map { async { tagIds("type:$it", refresh) } }.awaitAll()
        HashSet<Int>().apply { for (index in indexes) for (id in index) add(id) }
    }
    val filter = if (mode == FeedMode.LATEST || !search.hasIndexFilter) null
        else async { searchIds(search, refresh).toHashSet() }
    val base = when {
        // 여러 타입의 합집합은 한국어 인덱스 순서로 표시한다.
        mode == FeedMode.LATEST -> FeedIndex(searchIds(search, refresh))
        mode == FeedMode.RANKING -> FeedIndex(popularIds(period, refresh).distinct().toIntArray())
        // A missing-field subscription needs the full candidate list and metadata verification.
        liked.any { it in missingFields } -> FeedIndex(koreanIds(refresh).distinct().sortedDescending().toIntArray())
        else -> subscriptionIndex(liked, refresh)
    }
    val allowed = filter?.await()
    val typed = typeFilter?.await()
    if (allowed == null && typed == null) return@withContext base
    base.copy(ids = base.ids.filter { id ->
        (typed == null || id in typed) && (allowed == null || id in allowed)
    }.toIntArray())
}

private suspend fun OnlineRepository.subscriptionIndex(liked: Set<String>, refresh: Boolean) =
    coroutineScope {
        val union = HashSet<Int>()
        // Keep the next request moving even when a single index is slow to respond.
        val pending = ConcurrentLinkedQueue(liked)
        val failures = List(minOf(40, liked.size)) {
            async {
                var failed = 0
                while (true) {
                    val name = pending.poll() ?: break
                    val ids = try {
                        tagIds(name, refresh)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: IOException) {
                        null
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                    if (ids == null) failed++ else synchronized(union) {
                        for (id in ids) union.add(id)
                    }
                }
                failed
            }
        }.awaitAll().sum()
        if (failures == liked.size) throw SubscriptionUnavailable()
        FeedIndex(union.toIntArray().apply { sortDescending() }, failures)
    }
