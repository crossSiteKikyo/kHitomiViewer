package com.example.khitomiviewer.api

import com.example.khitomiviewer.repository.online.OnlineHttpException
import com.example.khitomiviewer.repository.online.OnlineRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class HttpCallsTest {
    @get:Rule val folder = TemporaryFolder()
    private val client = newHttpClient()

    @Test fun dispatcherAllowsConfiguredCdnConcurrency() {
        assertTrue(client.dispatcher.maxRequests >= MAX_CDN_REQUESTS)
        assertEquals(MAX_CDN_REQUESTS, client.dispatcher.maxRequestsPerHost)
    }

    @After fun close() {
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
    }

    private fun Request.reply(code: Int, body: String) = Response.Builder()
        .request(this).protocol(Protocol.HTTP_2).code(code).message("test")
        .body(body.toResponseBody()).build()

    @Test fun sharedClientKeepsHeadersSeparateAndPreservesCdnStatus() = runBlocking {
        val requests = mutableListOf<Request>()
        val testClient = client.newBuilder().addInterceptor { chain ->
            val request = chain.request()
            requests.add(request)
            when (request.url.encodedPath) {
                "/gg.js" -> request.reply(200, "config")
                "/repos/crossSiteKikyo/kHitomiViewer/releases/latest" ->
                    request.reply(200, """{"tag_name":"v1","name":"release","extra":1}""")
                else -> request.reply(429, "busy")
            }
        }.build()
        val api = HitomiApi(testClient)
        assertEquals("config", api.getGgjs())
        assertEquals("v1", GithubApi(testClient).getLatestRelease().tag_name)
        val repo = OnlineRepository(api, folder.root)
        val failure = runCatching { repo.tagIds("artist:a/b #") }.exceptionOrNull()
        assertEquals(429, (failure as OnlineHttpException).status)
        assertEquals(3, requests.size)
        assertEquals("https://hitomi.la/", requests.first().header("Referer"))
        assertNull(requests[1].header("Referer"))
        assertEquals("https://hitomi.la/", requests.last().header("Referer"))
        assertEquals("/n/artist/a%2Fb%20%23-korean.nozomi", requests.last().url.encodedPath)
    }

    @Test fun coroutineCancellationCancelsRunningCall() = runBlocking {
        val started = CompletableDeferred<Call>()
        val release = CountDownLatch(1)
        val testClient = client.newBuilder().addInterceptor { chain ->
            started.complete(chain.call())
            release.await(5, TimeUnit.SECONDS)
            throw IOException("cancelled")
        }.build()
        val job = launch { HitomiApi(testClient).getGgjs() }
        try {
            val call = withTimeout(5_000) { started.await() }
            job.cancelAndJoin()
            assertTrue(call.isCanceled())
        } finally {
            release.countDown()
        }
    }
}
