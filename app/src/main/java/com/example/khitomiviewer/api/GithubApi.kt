package com.example.khitomiviewer.api

import com.example.khitomiviewer.json.GithubReleasesApi
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

class GithubApi(private val client: OkHttpClient) {
    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        allowSpecialFloatingPointValues = true
        useArrayPolymorphism = true
        prettyPrint = true
    }

    suspend fun getLatestRelease(): GithubReleasesApi {
        val url = "https://api.github.com/repos/crossSiteKikyo/kHitomiViewer/releases/latest"
        val request = Request.Builder().url(url).build()
        val body = client.newCall(request).awaitBytes().decodeToString()
        return json.decodeFromString<GithubReleasesApi>(body)
    }
}
