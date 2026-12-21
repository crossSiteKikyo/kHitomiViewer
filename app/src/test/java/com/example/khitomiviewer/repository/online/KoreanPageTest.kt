package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.api.HitomiApi
import com.example.khitomiviewer.api.newHttpClient
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer

class KoreanPageTest {
    @get:Rule val folder = TemporaryFolder()
    private val requests = mutableListOf<String?>()
    private var ids = (1..403).toList()
    private var version = "a"
    private var status = 206
    private var overrideRange: String? = null
    private val client = newHttpClient().newBuilder().addInterceptor { chain ->
        val request = chain.request()
        val range = request.header("Range")
        requests.add(range)
        val all = ByteBuffer.allocate(ids.size * 4).apply { ids.forEach { putInt(it) } }.array()
        val partial = range != null && status == 206
        val start = if (partial) range!!.substringAfter('=').substringBefore('-').toInt() else 0
        val end = if (partial) minOf(all.size, range!!.substringAfter('-').toInt() + 1) else all.size
        Response.Builder().request(request).protocol(Protocol.HTTP_2)
            .code(if (range == null) 200 else status).message("test")
            .header("ETag", version)
            .header("Content-Range", overrideRange ?: "bytes $start-${end - 1}/${all.size}")
            .body(all.copyOfRange(start, end).toResponseBody()).build()
    }.build()
    private val repo by lazy { OnlineRepository(HitomiApi(client), folder.root) }

    @After fun close() {
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
    }

    @Test fun rangesAndFullIndexHaveIndependentCaches() = runBlocking {
        val first = repo.latestPage(null, false)
        assertEquals(200, first.ids.size)
        assertArrayEquals(first.ids, repo.latestPage(null, false).ids)
        val second = repo.latestPage(first.next!!, false)
        val last = repo.latestPage(second.next!!, false)
        assertNull(last.next)
        assertEquals(ids, (first.ids + second.ids + last.ids).toList())
        assertEquals(ids, repo.koreanIds().toList())
        repo.latestPage(null, true)
        assertEquals(listOf("bytes=0-799", "bytes=800-1599", "bytes=1600-2399", null, "bytes=0-799"), requests)
    }

    @Test fun insertedAndRemovedEntriesDoNotShiftTheContinuation() = runBlocking {
        val first = repo.latestPage(null, false)
        ids = listOf(900, 901) + ids
        version = "b"
        val second = repo.latestPage(first.next!!, false)
        assertEquals((201..398).toList(), second.ids.toList())
        ids = ids.drop(2)
        version = "c"
        val last = repo.latestPage(second.next!!, false)
        assertEquals((399..403).toList(), last.ids.toList())
        assertNull(last.next)
    }

    @Test fun ignoredRangeIsSlicedAndExactMultipleStops() = runBlocking {
        ids = ids.take(400)
        status = 200
        val first = repo.latestPage(null, false)
        val last = repo.latestPage(first.next!!, false)
        assertNull(last.next)
        assertEquals(ids, (first.ids + last.ids).toList())
    }

    @Test fun lostBoundaryRequiresRefreshInsteadOfSkippingAhead() = runBlocking {
        val first = repo.latestPage(null, false)
        ids = ids.filterNot { it == 200 }
        version = "b"
        assertTrue(runCatching { repo.latestPage(first.next!!, false) }.exceptionOrNull() is IndexChanged)
        status = 416
        assertTrue(runCatching { repo.latestPage(first.next!!, false) }.exceptionOrNull() is IndexChanged)
    }

    @Test fun interruptedPageCanBeRetriedAndInvalidRefreshDoesNotReplaceCache() = runBlocking {
        val first = repo.latestPage(null, false)
        status = 429
        val failure = runCatching { repo.latestPage(first.next!!, false) }.exceptionOrNull()
        assertEquals(429, (failure as OnlineHttpException).status)
        status = 206
        assertEquals(201, repo.latestPage(first.next!!, false).ids.first())
        overrideRange = "bytes 4-799/1612"
        assertTrue(runCatching { repo.latestPage(null, true) }.exceptionOrNull() is InvalidResponse)
        assertArrayEquals(first.ids, repo.latestPage(null, false).ids)
    }
}
