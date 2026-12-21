package com.example.khitomiviewer.api

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

internal val cdnBaseUrl = "https://ltn.gold-usergeneratedcontent.net/".toHttpUrl()

class HitomiApi(private val client: OkHttpClient) {
    internal fun call(path: String, range: LongRange? = null) = client.newCall(
        Request.Builder()
            .url(cdnBaseUrl.newBuilder().addEncodedPathSegments(path).build())
            .header("Referer", "https://hitomi.la/")
            .apply { if (range != null) header("Range", "bytes=${range.first}-${range.last}") }
            .build()
    )

    suspend fun getGgjs(): String = call("gg.js").awaitBytes().decodeToString()
}
