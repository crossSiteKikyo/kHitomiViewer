package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.room.entity.Tag
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl

// Hitomi's suggestion service uses one encoded path segment per character.
internal fun suggestionUrl(input: String): HttpUrl? {
    val text = input.trim().lowercase()
    if (text.isEmpty()) return null
    val prefix = text.substringBefore(':', "global")
    val field = when (val key = tagPrefixes[prefix] ?: prefix) {
        "parody" -> "series"
        "global", "artist", "group", "series", "character", "female", "male", "tag" -> key
        else -> return null
    }
    val term = text.substringAfter(':').trim()
    if (term.length > 100 || term.any { it.isSurrogate() || it.isISOControl() }) return null
    val path = HttpUrl.Builder().scheme("https").host("tagindex.hitomi.la")
    // A bare namespace has its own ranked list, e.g. female: -> /female.json.
    if (term.isEmpty()) return path.addPathSegment("$field.json").build()
    path.addPathSegment(field)
    for ((i, char) in term.withIndex()) {
        val segment = when (char) {
            ' ' -> "_"
            '/' -> "slash"
            '.' -> "dot"
            else -> char.toString()
        }
        path.addPathSegment(if (i == term.lastIndex) "$segment.json" else segment)
    }
    return path.build()
}

internal fun parseSuggestions(bytes: ByteArray): List<String> {
    val rows = try {
        Json.parseToJsonElement(bytes.decodeToString()) as? JsonArray
    } catch (_: SerializationException) {
        null
    } ?: throw InvalidResponse("Invalid tag suggestions")
    return rows.mapNotNull { entry ->
        val row = entry as? JsonArray ?: throw InvalidResponse("Invalid tag record")
        fun string(index: Int) = (row.getOrNull(index) as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw InvalidResponse("Invalid tag field")
        val name = string(0).trim()
        if (name.isBlank()) return@mapNotNull null
        when (val field = string(2)) {
            "tag" -> name
            "series" -> "parody:$name"
            "artist", "group", "character", "male", "female" -> "$field:$name"
            else -> null // Language and type filters are not gallery tags in the app.
        }
    }.distinct()
}

internal fun mergeSuggestions(local: List<Tag>, remote: List<Tag>, selected: List<Tag>): List<Tag> {
    val excluded = selected.mapTo(hashSetOf()) { it.name }
    val localByName = local.associateBy { it.name }
    val ranked = remote.map { tag ->
        if (tag.koreanName != null) tag else localByName[tag.name] ?: tag
    }
    return (ranked + local).filter { excluded.add(it.name) }.take(25)
}
