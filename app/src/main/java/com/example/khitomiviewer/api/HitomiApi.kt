package com.example.khitomiviewer.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.statement.bodyAsText

class HitomiApi {
    val hitomiClient = HttpClient(CIO) {
        defaultRequest {
            headers {
                append("Referer", "https://hitomi.la/")
            }
        }
    }

    suspend fun getGgjs(): String {
        val url = "https://ltn.gold-usergeneratedcontent.net/gg.js"
        val response = hitomiClient.get(url)
        return response.bodyAsText()
    }
}
