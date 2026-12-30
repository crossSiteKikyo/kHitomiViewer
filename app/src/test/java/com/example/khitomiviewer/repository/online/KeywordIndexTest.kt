package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

class KeywordIndexTest {
    @get:Rule val folder = TemporaryFolder()
    private val requests = AtomicInteger()
    private var version = 1
    private var invalid = false

    private fun ints(vararg values: Int) =
        ByteBuffer.allocate(4 * values.size).apply { values.forEach { putInt(it) } }.array()

    private fun key(term: String) = ByteBuffer.wrap(
        MessageDigest.getInstance("SHA-256").digest(term.encodeToByteArray())
    ).int

    private val repo by lazy {
        OnlineRepository(OnlineCache(folder.root), fetchRange = { path, range ->
            requests.incrementAndGet()
            when {
                !path.contains(".$version.") -> throw OnlineHttpException(404)
                invalid -> byteArrayOf(0)
                path.endsWith(".index") -> ByteBuffer.allocate(464).apply {
                    val root = range.first == 0L
                    putInt(1).putInt(4).putInt(key(if (root) "love" else "여름"))
                    putInt(1).putLong(if (root) 0L else 16L).putInt(16)
                    if (root) putLong(464L).putLong(464L)
                }.array()
                range == 0L..15L -> ints(3, 9, 4, 1)
                range == 16L..31L -> ints(3, 8, 4, 9)
                else -> error("Unexpected range")
            }
        }) { path ->
            when (path) {
                KOREAN_INDEX -> ints(4, 8, 9)
                "galleriesindex/version" -> version.toString().encodeToByteArray()
                "popular/week-korean.nozomi" -> ints(8, 9, 4)
                tagPath("artist:a") -> ints(8, 4)
                tagPath("type:imageset") -> ints(8, 9)
                else -> error(path)
            }
        }
    }

    @Test fun keywordsIntersectWithKoreanTagsRankAndId() = runBlocking {
        val query = OnlineSearch(keywords = " LOVE  여름 love ")
        assertEquals(listOf("love", "여름"), query.terms)
        suspend fun feed(mode: FeedMode, search: OnlineSearch) =
            repo.feedIndex(mode, RankPeriod.WEEK, search, setOf("artist:a"), false).ids
        assertArrayEquals(intArrayOf(4, 9), feed(FeedMode.LATEST, query))
        assertEquals(4, requests.get())
        val typed = repo.feedIndex(FeedMode.LATEST, RankPeriod.WEEK, query, emptySet(), false, setOf("imageset"))
        assertArrayEquals(intArrayOf(9), typed.ids)
        assertArrayEquals(intArrayOf(9, 4), feed(FeedMode.RANKING, query))
        assertArrayEquals(intArrayOf(4), feed(FeedMode.SUBSCRIPTIONS, query))
        assertArrayEquals(intArrayOf(4), repo.searchIds(query.copy(tags = listOf(Tag(name = "artist:a"))), false))
        assertTrue(repo.searchIds(query.copy(gid = 8), false).isEmpty())
        assertEquals(4, requests.get())
        assertTrue(repo.searchIds(OnlineSearch(keywords = "unknown"), false).isEmpty())
    }

    @Test fun expiredVersionAndBrokenNodesAreNotEmptyResults() = runBlocking {
        repo.keywordVersion(false)
        version++
        invalid = true
        val query = OnlineSearch(keywords = "love")
        assertTrue(runCatching { repo.searchIds(query, false) }.exceptionOrNull() is InvalidResponse)
        invalid = false
        assertArrayEquals(intArrayOf(4, 9), repo.searchIds(query, false))
    }
}
