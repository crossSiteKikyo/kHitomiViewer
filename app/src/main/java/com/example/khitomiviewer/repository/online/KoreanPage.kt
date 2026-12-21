package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.api.HitomiApi
import com.example.khitomiviewer.api.awaitResponse
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val KOREAN_INDEX = "n/index-korean.nozomi"
internal const val PAGE_IDS = 200
private const val PAGE_BYTES = PAGE_IDS * Int.SIZE_BYTES
private val contentRange = Regex("""bytes (\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)

@Serializable
internal data class KoreanPage(val ids: IntArray, val total: Int, val version: String?) {
    fun encode() = Json.encodeToString(serializer(), this).encodeToByteArray()
}

internal fun decodeFirstPage(bytes: ByteArray): KoreanPage {
    val page = try {
        Json.decodeFromString<KoreanPage>(bytes.decodeToString())
    } catch (_: IllegalArgumentException) {
        throw InvalidResponse("Invalid cached index page")
    }
    if (page.total <= 0 || page.ids.size != minOf(PAGE_IDS, page.total) || page.ids.any { it <= 0 }) {
        throw InvalidResponse("Invalid cached index length")
    }
    return page
}

internal suspend fun HitomiApi.fetchKoreanPage(offset: Int): KoreanPage {
    val start = offset.toLong() * Int.SIZE_BYTES
    val range = start until start + PAGE_BYTES
    return call(KOREAN_INDEX, range).awaitResponse { response ->
        val version = response.header("ETag") ?: response.header("Last-Modified")
        val body = response.body ?: throw InvalidResponse("Empty index response")
        when (response.code) {
            206 -> {
                val (first, last, total) = contentRange.matchEntire(response.header("Content-Range").orEmpty())
                    ?.destructured ?: throw InvalidResponse("Missing index range")
                val size = total.toIntOrNull() ?: throw InvalidResponse("Invalid index size")
                val end = minOf(range.last, size - 1L)
                if (size % 4 != 0 || start >= size || first.toLongOrNull() != start || last.toLongOrNull() != end) {
                    throw InvalidResponse("Unexpected index range")
                }
                val bytes = body.bytes()
                if (bytes.size.toLong() != end - start + 1) throw InvalidResponse("Truncated index range")
                KoreanPage(parseIds(bytes), size / 4, version)
            }
            200 -> {
                // A proxy may ignore Range. Never interpret a full response as a later page.
                val all = parseIds(body.bytes())
                KoreanPage(all.copyOfRange(minOf(offset, all.size), minOf(offset + PAGE_IDS, all.size)), all.size, version)
            }
            416 -> throw IndexChanged()
            else -> throw OnlineHttpException(response.code)
        }
    }
}

internal data class KoreanCursor(val offset: Int, val total: Int, val version: String?, val lastId: Int)

internal suspend fun OnlineRepository.latestPage(previous: KoreanCursor?, refresh: Boolean): FeedIndex {
    var offset = previous?.offset ?: 0
    var page = koreanPage(offset, refresh)
    var skip = 0
    if (previous != null && (page.total != previous.total || page.version == null || page.version != previous.version)) {
        // New uploads shift page boundaries. Resume immediately after the last consumed ID.
        var anchor = page.ids.indexOf(previous.lastId)
        if (anchor < 0) {
            offset = (previous.offset + (page.total - previous.total) - 1).coerceAtLeast(0)
            page = koreanPage(offset, refresh = true)
            anchor = page.ids.indexOf(previous.lastId)
            if (anchor < 0) throw IndexChanged()
        }
        skip = anchor + 1
    }
    val end = offset + page.ids.size
    val next = if (end < page.total) KoreanCursor(end, page.total, page.version, page.ids.last()) else null
    return FeedIndex(if (skip == 0) page.ids else page.ids.copyOfRange(skip, page.ids.size), next = next)
}

internal class IndexChanged : java.io.IOException("Gallery index changed")
