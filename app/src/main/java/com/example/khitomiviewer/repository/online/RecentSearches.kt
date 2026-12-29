package com.example.khitomiviewer.repository.online

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException

private const val LIMIT = 50
private val historyKey = stringPreferencesKey("recent_searches")
private val favoritesKey = stringPreferencesKey("favorite_searches")

// 번역명과 좋아요 상태는 저장하지 않는다. 같은 조건이어도 마지막 입력 순서는 유지한다.
@Serializable
private data class SavedSearch(val tags: List<String>, val keywords: String, val gid: Int?) {
    constructor(query: OnlineSearch) : this(query.names.toList(), query.keywords.trim(), query.gid)

    val key get() = SearchKey(tags.toSet(), keywordTerms(keywords).toSet(), gid)
}

private fun decodeSearches(raw: String?): List<SavedSearch> {
    if (raw == null) return emptyList()
    return try {
        Json.decodeFromString<List<SavedSearch>>(raw)
    } catch (_: SerializationException) {
        emptyList()
    }
}

internal class RecentSearches(
    private val store: DataStore<Preferences>,
    private val resolveTag: (String) -> Tag
) {
    val entries = searches(historyKey)
    val favorites = searches(favoritesKey)

    private fun searches(key: Preferences.Key<String>) = store.data.map { it[key] }.distinctUntilChanged().map { raw ->
        decodeSearches(raw).map { saved ->
            OnlineSearch(saved.tags.map(resolveTag), saved.keywords, saved.gid)
        }
    }.catch { error ->
        if (error is IOException) emit(emptyList()) else throw error
    }.flowOn(Dispatchers.IO)

    suspend fun record(query: OnlineSearch) {
        if (!query.active) return
        val entry = SavedSearch(query)
        val key = query.key
        store.edit { prefs ->
            val previous = decodeSearches(prefs[historyKey])
            if (previous.firstOrNull() == entry) return@edit
            val rest = previous.filterNot { it.key == key }.take(LIMIT - 1)
            prefs[historyKey] = Json.encodeToString(listOf(entry) + rest)
        }
    }

    suspend fun setFavorite(query: OnlineSearch, enabled: Boolean) {
        if (!query.active) return
        if (!enabled) return removeFrom(favoritesKey, query)
        val key = query.key
        store.edit { prefs ->
            val previous = decodeSearches(prefs[favoritesKey])
            if (previous.none { it.key == key }) {
                prefs[favoritesKey] = Json.encodeToString(listOf(SavedSearch(query)) + previous)
            }
        }
    }

    suspend fun remove(query: OnlineSearch) = removeFrom(historyKey, query)

    private suspend fun removeFrom(listKey: Preferences.Key<String>, query: OnlineSearch) {
        val key = query.key
        store.edit { prefs ->
            val remaining = decodeSearches(prefs[listKey]).filterNot { it.key == key }
            if (remaining.isEmpty()) prefs.remove(listKey)
            else prefs[listKey] = Json.encodeToString(remaining)
        }
    }

    suspend fun clear() {
        store.edit { it.remove(historyKey) }
    }
}
