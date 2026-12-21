package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.api.HitomiApi
import com.example.khitomiviewer.api.awaitResponse
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.nio.ByteBuffer
import java.security.MessageDigest

// Hitomi searchlib.js uses 16 keys and 17 child offsets per big-endian B-tree node.
private const val NODE_BYTES = 464
private const val MAX_KEYS = 16
private const val MAX_IDS = 10_000_000

internal suspend fun HitomiApi.fetchIndexRange(path: String, range: LongRange): ByteArray =
    call(path, range).awaitResponse { response ->
        // A 200 fallback could download the entire multi-gigabyte index.
        if (response.code != 206) throw OnlineHttpException(response.code)
        val header = response.header("Content-Range").orEmpty()
        val size = range.last - range.first + 1
        if (header.substringBefore('/') != "bytes ${range.first}-${range.last}" ||
            (header.substringAfter('/').toLongOrNull() ?: 0) <= range.last
        ) throw InvalidResponse("Wrong keyword index range")
        val source = response.body?.source() ?: throw InvalidResponse("Missing keyword index")
        val bytes = source.readByteArray(size)
        if (!source.exhausted()) throw InvalidResponse("Oversized keyword index range")
        bytes
    }

internal suspend fun OnlineRepository.keywordIndexes(terms: List<String>, refresh: Boolean): List<IntArray> {
    val version = keywordVersion(refresh)
    try {
        return lookupTerms(version, terms)
    } catch (e: OnlineHttpException) {
        // A cached version can disappear during an index rebuild.
        if (e.status !in listOf(404, 410, 416)) throw e
        val current = keywordVersion(true)
        if (current == version) throw e
        return lookupTerms(current, terms)
    }
}

private suspend fun OnlineRepository.lookupTerms(version: String, terms: List<String>) = coroutineScope {
    val prefix = "galleriesindex/galleries.$version"
    terms.map { term -> async { lookupTerm(prefix, term) } }.awaitAll()
}

private data class IndexNode(val keys: List<UInt>, val ranges: List<LongRange>, val children: LongArray)

private fun decodeNode(bytes: ByteArray): IndexNode {
    if (bytes.size != NODE_BYTES) throw InvalidResponse("Invalid keyword node length")
    val buffer = ByteBuffer.wrap(bytes)
    val count = buffer.int
    if (count !in 0..MAX_KEYS) throw InvalidResponse("Invalid keyword key count")
    val keys = List(count) {
        if (buffer.int != 4) throw InvalidResponse("Invalid keyword key length")
        buffer.int.toUInt()
    }
    if (buffer.int != count) throw InvalidResponse("Invalid keyword record count")
    val ranges = List(count) {
        val offset = buffer.long
        val length = buffer.int
        if (length !in 8..(MAX_IDS + 1) * 4 || length % 4 != 0 || offset !in 0..Long.MAX_VALUE - length)
            throw InvalidResponse("Invalid keyword record range")
        offset until offset + length
    }
    val children = LongArray(MAX_KEYS + 1) { buffer.long }
    return IndexNode(keys, ranges, children)
}

private suspend fun OnlineRepository.lookupTerm(prefix: String, term: String): IntArray {
    val digest = MessageDigest.getInstance("SHA-256").digest(term.encodeToByteArray())
    val key = ByteBuffer.wrap(digest).int.toUInt()
    var offset = 0L
    val visited = mutableSetOf<Long>()
    while (visited.size < 16 && visited.add(offset)) {
        if (offset !in 0..Long.MAX_VALUE - NODE_BYTES) throw InvalidResponse("Invalid keyword node offset")
        val node = indexRange("$prefix.index", offset until offset + NODE_BYTES, ::decodeNode)
        val position = node.keys.binarySearch(key)
        if (position >= 0) {
            return indexRange("$prefix.data", node.ranges[position]) { bytes ->
                val data = ByteBuffer.wrap(bytes)
                if (bytes.size < 8 || bytes.size % 4 != 0 || data.int != bytes.size / 4 - 1)
                    throw InvalidResponse("Invalid keyword result length")
                IntArray(bytes.size / 4 - 1) {
                    data.int.also { if (it <= 0) throw InvalidResponse("Invalid keyword gallery ID") }
                }
            }
        }
        offset = node.children[-position - 1]
        if (offset == 0L) return intArrayOf()
    }
    throw InvalidResponse("Invalid keyword index traversal")
}
