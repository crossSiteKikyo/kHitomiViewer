package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.api.HitomiApi
import com.example.khitomiviewer.api.MAX_CDN_REQUESTS
import com.example.khitomiviewer.api.awaitBytes
import com.example.khitomiviewer.api.cdnBaseUrl
import com.example.khitomiviewer.json.GalleryInfo
import com.example.khitomiviewer.json.GalleryFiles
import com.example.khitomiviewer.repository.GalleryFullInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import org.jsoup.Jsoup
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

internal class InvalidResponse(reason: String) : IOException(reason)
class OnlineHttpException(val status: Int) : IOException("CDN HTTP $status")

/** Room-independent data source. Caller owns the shared client and the lifetime of each request. */
class OnlineRepository internal constructor(
    private val cache: OnlineCache,
    maxRequests: Int = 20,
    private val fetchPage: suspend (Int) -> KoreanPage = { error("No range provider") },
    private val fetchRange: suspend (String, LongRange) -> ByteArray = { _, _ -> error("No index provider") },
    private val fetchSuggestions: suspend (HttpUrl) -> ByteArray = { error("No tag suggestion provider") },
    private val fetch: suspend (String) -> ByteArray
) {
    internal constructor(api: HitomiApi, directory: File) : this(
        OnlineCache(directory), MAX_CDN_REQUESTS, api::fetchKoreanPage, api::fetchIndexRange,
        { path -> api.call(path).awaitBytes(::OnlineHttpException) },
        { path -> api.call(path).awaitBytes(::OnlineHttpException) }
    )

    private val permits = Semaphore(maxRequests)
    internal val blockedCache = cache.blockedIndexCache()

    // Cache the combined result, not thousands of individual responses.
    internal suspend fun blockedTagIds(name: String): IntArray = withContext(Dispatchers.IO) {
        val path = tagPath(name)
        parseIds(download { fetch(path) })
    }
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun koreanIds(refresh: Boolean = false): IntArray =
        load(KOREAN_INDEX, 5, refresh, ::parseIds)

    internal suspend fun keywordVersion(refresh: Boolean) =
        load("galleriesindex/version", 5, refresh) { bytes ->
            bytes.decodeToString().trim().takeIf { it.toLongOrNull() != null && it.all(Char::isDigit) }
                ?: throw InvalidResponse("Invalid keyword index version")
        }

    // Versioned files are immutable. Include the byte range in both cache keys and locks.
    internal suspend fun <T> indexRange(path: String, range: LongRange, decode: (ByteArray) -> T): T =
        withContext(Dispatchers.IO) {
            cache.get("$path#$range", 86_400_000L, false, decode) {
                download { fetchRange(path, range) }
            }
        }

    internal suspend fun koreanPage(offset: Int, refresh: Boolean): KoreanPage = withContext(Dispatchers.IO) {
        if (offset != 0) return@withContext download { fetchPage(offset) }
        // Cache the first range separately. Later offsets belong to the current scroll session.
        cache.get("$KOREAN_INDEX:first-$PAGE_IDS", 5 * 60_000L, refresh, ::decodeFirstPage) {
            download { fetchPage(0) }.encode()
        }
    }

    internal suspend fun suggestTags(input: String): List<String> = withContext(Dispatchers.IO) {
        val url = suggestionUrl(input) ?: return@withContext emptyList()
        cache.get(url.toString(), 30 * 60_000L, false, ::parseSuggestions) {
            download { fetchSuggestions(url) }
        }
    }

    suspend fun popularIds(period: RankPeriod, refresh: Boolean = false): IntArray =
        load("popular/${period.key}-korean.nozomi", 5, refresh, ::parseIds)

    suspend fun tagIds(tagName: String, refresh: Boolean = false): IntArray =
        load(tagPath(tagName), 30, refresh, ::parseIds)

    suspend fun info(id: Int, refresh: Boolean = false): GalleryInfo {
        require(id > 0)
        return load("galleries/$id.js", 60, refresh) { bytes ->
            val body = bytes.decodeToString().trim().removePrefix("var galleryinfo = ").removeSuffix(";")
            val info = try {
                json.decodeFromString<GalleryInfo>(body)
            } catch (_: SerializationException) {
                throw InvalidResponse("Invalid gallery JSON")
            }
            if (info.id.toIntOrNull() != id) throw InvalidResponse("Gallery ID mismatch")
            info
        }
    }

    /** Resolve URLs only after the caller has checked the metadata against its filters. */
    suspend fun withThumbnails(info: GalleryInfo, refresh: Boolean = false): GalleryFullInfo {
        val id = info.id.toInt()
        require(id > 0)
        val first = info.files.firstOrNull()
        val middle = info.files.getOrNull(info.files.size / 2)
        val firstUrl = first?.let { listThumbnail(it.hash) }
        val middleUrl = middle?.let { listThumbnail(it.hash) }
        if (firstUrl != null && middleUrl != null) {
            return GalleryFullInfo(info, firstUrl, middleUrl, first.thumbnailRatio(), middle.thumbnailRatio())
        }
        val urls = thumbnails(id, refresh)
        val secondUrl = urls.getOrElse(1) { urls.first() }
        val second = if (secondUrl == urls.first()) first else middle
        return GalleryFullInfo(info, urls.first(), secondUrl, first.thumbnailRatio(), second.thumbnailRatio())
    }

    internal suspend fun thumbnails(id: Int, refresh: Boolean = false) =
        load("galleryblock/$id.html", 60, refresh, ::parseThumbnails)

    private suspend fun <T> load(
        path: String, ttlMinutes: Long, refresh: Boolean, decode: (ByteArray) -> T
    ): T = withContext(Dispatchers.IO) {
        cache.get(path, ttlMinutes * 60_000L, refresh, decode) { download { fetch(path) } }
    }

    private suspend fun <T : Any> download(request: suspend () -> T): T {
        var retries = 0
        while (true) {
            try {
                return permits.withPermit {
                    withTimeoutOrNull(12_000) { request() } ?: throw IOException("CDN request timed out")
                }
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                if (e is OnlineHttpException && e.status !in listOf(408, 500, 502, 503, 504)) throw e
                if (retries == 2) throw e
                delay(300L shl retries++)
            }
        }
    }
}

internal fun tagPath(name: String): String {
    val prefix = name.substringBefore(':', "")
    val value = name.substringAfter(':')
    val area = when (prefix) {
        "artist", "group", "character", "type", "series" -> prefix
        "parody" -> "series"
        else -> "tag"
    }
    val term = if (area == "tag") name else value
    require(term.isNotBlank())
    return cdnBaseUrl.newBuilder()
        .addPathSegment("n").addPathSegment(area).addPathSegment("$term-korean.nozomi")
        .build().encodedPath.removePrefix("/")
}

internal fun parseIds(bytes: ByteArray): IntArray {
    if (bytes.isEmpty() || bytes.size % 4 != 0) throw InvalidResponse("Invalid index length")
    // A proxy error page can also have a length divisible by four.
    if (bytes.take(4).all { it.toInt() in 32..126 }) throw InvalidResponse("Text instead of index")
    val buffer = ByteBuffer.wrap(bytes)
    return IntArray(bytes.size / 4) {
        val id = buffer.int
        if (id <= 0) throw InvalidResponse("Invalid gallery ID")
        id
    }
}

private val imageHash = Regex("[0-9a-f]{64}")

internal const val DEFAULT_THUMBNAIL_RATIO = 0.75f

private fun GalleryFiles?.thumbnailRatio(): Float =
    if (this != null && width > 0 && height > 0) width.toFloat() / height else DEFAULT_THUMBNAIL_RATIO

private fun listThumbnail(hash: String): String? {
    if (!imageHash.matches(hash)) return null
    val pair = hash.substring(hash.length - 3, hash.length - 1)
    return "https://tn.gold-usergeneratedcontent.net/webpbigtn/${hash.last()}/$pair/$hash.webp"
}

private fun parseThumbnails(bytes: ByteArray): List<String> {
    val doc = Jsoup.parse(bytes.decodeToString(), "https://hitomi.la/")
    val urls = doc.select(".dj-img-cont picture img[data-src]")
        .take(2).map { it.absUrl("data-src") }
    if (urls.isEmpty() || urls.any { !it.startsWith("https://") }) {
        throw InvalidResponse("Missing or invalid thumbnail URL")
    }
    return urls
}
