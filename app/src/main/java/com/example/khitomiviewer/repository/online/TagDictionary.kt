package com.example.khitomiviewer.repository.online

import android.content.res.AssetManager
import com.example.khitomiviewer.room.entity.Tag
import kotlinx.serialization.json.Json
import java.io.InputStream

internal val tagPrefixes = mapOf(
    "작가" to "artist", "그룹" to "group", "패러디" to "parody",
    "캐릭터" to "character", "남성" to "male", "여성" to "female"
)

internal class TagQuery(input: String) {
    private val raw = input.trim()
    private val key = raw.substringBefore(':', "").trim().lowercase()
    val prefix = tagPrefixes[key] ?: when (key) {
        "series" -> "parody"
        in tagPrefixes.values -> key
        else -> null
    }
    val term = if (prefix == null) raw else raw.substringAfter(':').trim()
    val korean = term.any { it in '가'..'힣' || it in 'ㄱ'..'ㅣ' }
    private val namespace = prefix?.let { "$it:" }

    fun accepts(name: String) = namespace == null || name.startsWith(namespace, ignoreCase = true)

    fun rank(name: String, translation: String?): Int? {
        if (!accepts(name) || raw.isEmpty()) return null
        if (term.isEmpty()) return 1
        return minOf(match(name), translation?.let(::match) ?: 3).takeIf { it < 3 }
    }

    private fun match(label: String): Int {
        val start = label.indexOf(':') + 1
        if (label.startsWith(term, start, ignoreCase = true)) {
            return if (start + term.length == label.length) 0 else 1
        }
        if (prefix == null && label.startsWith(term, ignoreCase = true)) return 1
        return if (label.indexOf(term, if (prefix == null) 0 else start, ignoreCase = true) >= 0) 2 else 3
    }
}

internal class TagDictionary(names: List<String>, private val translations: Map<String, String>) {
    private val vocabulary = (names + translations.keys).distinct()

    fun tag(name: String) = Tag(name = name, koreanName = translations[name])

    fun search(
        input: String, excluded: Set<String>, limit: Int = 15,
        extra: Sequence<String> = emptySequence()
    ): List<Tag> {
        if (input.isBlank() || limit <= 0) return emptyList()
        val query = TagQuery(input)
        val buckets = List(3) { linkedSetOf<String>() }
        for (name in vocabulary.asSequence() + extra) {
            if (name in excluded) continue
            val rank = query.rank(name, translations[name]) ?: continue
            if (buckets[rank].size < limit) buckets[rank].add(name)
            if (buckets[0].size == limit || (query.term.isEmpty() && buckets[1].size == limit)) break
        }
        return buckets.flatten().take(limit).map(::tag)
    }

    companion object {
        fun load(assets: AssetManager): TagDictionary = load { assets.open(it) }

        internal fun load(open: (String) -> InputStream): TagDictionary {
            fun translations(file: String) = open(file).bufferedReader().use {
                Json.decodeFromString<Map<String, String>>(it.readText())
            }
            val names = open("tag_names.txt").bufferedReader().use { it.readLines() }
            return TagDictionary(
                names,
                translations("tags_ko.json") + translations("tags_parody_ko.json") +
                    translations("tags_character_ko.json")
            )
        }
    }
}
