package com.example.khitomiviewer.repository.online

import android.content.res.AssetManager
import com.example.khitomiviewer.room.entity.Tag
import kotlinx.serialization.json.Json

internal val tagPrefixes = mapOf(
    "작가" to "artist", "그룹" to "group", "패러디" to "parody",
    "캐릭터" to "character", "남성" to "male", "여성" to "female"
)

internal class TagDictionary(names: List<String>, private val translations: Map<String, String>) {
    private val vocabulary = (names + translations.keys).distinct()

    fun tag(name: String) = Tag(name = name, koreanName = translations[name])

    fun search(input: String, excluded: Set<String>, limit: Int = 15): List<Tag> {
        val raw = input.trim()
        val prefix = tagPrefixes[raw.substringBefore(':', "")]
        val text = if (prefix == null) raw else "$prefix:${raw.substringAfter(':').trim()}"
        if (text.isEmpty()) return emptyList()
        // Exact names and translated terms precede substring matches, even for short queries.
        return vocabulary.asSequence().filter { name ->
            name !in excluded && (name.contains(text, true) || translations[name]?.contains(raw, true) == true)
        }.sortedBy { name ->
            val ko = translations[name]
            when {
                name.equals(text, true) || ko.equals(raw, true) -> 0
                name.substringAfter(':').equals(text, true) || ko?.substringAfter(':').equals(text, true) -> 1
                name.startsWith(text, true) || ko?.startsWith(text, true) == true -> 2
                else -> 3
            }
        }.take(limit).map(::tag).toList()
    }

    companion object {
        fun load(assets: AssetManager): TagDictionary {
            fun translations(file: String) = assets.open(file).bufferedReader().use {
                Json.decodeFromString<Map<String, String>>(it.readText())
            }
            val names = assets.open("tag_names.txt").bufferedReader().use { it.readLines() }
            return TagDictionary(
                names,
                translations("tags_ko.json") + translations("tags_parody_ko.json") +
                    translations("tags_character_ko.json")
            )
        }
    }
}
