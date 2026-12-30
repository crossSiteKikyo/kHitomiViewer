package com.example.khitomiviewer.api

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

internal const val MAX_CDN_REQUESTS = 80

internal fun newHttpClient() = OkHttpClient.Builder()
    .dispatcher(Dispatcher().apply {
        maxRequests = maxOf(maxRequests, MAX_CDN_REQUESTS)
        maxRequestsPerHost = MAX_CDN_REQUESTS
    })
    .callTimeout(12, TimeUnit.SECONDS)
    .build()

internal suspend fun Call.awaitBytes(
    httpError: (Int) -> IOException = { IOException("HTTP $it") }
): ByteArray = awaitResponse {
    if (it.code != 200) throw httpError(it.code)
    it.body?.bytes() ?: throw IOException("Missing response body")
}

// Keep cancellation attached until the body has been read and the response closed.
internal suspend fun <T> Call.awaitResponse(read: (Response) -> T): T = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            continuation.resumeWith(runCatching { response.use(read) })
        }
    })
}
