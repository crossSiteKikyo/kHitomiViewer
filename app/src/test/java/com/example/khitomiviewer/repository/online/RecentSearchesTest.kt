package com.example.khitomiviewer.repository.online

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecentSearchesTest {
    @get:Rule val folder = TemporaryFolder()

    private suspend fun withHistory(
        resolve: (String) -> Tag = { Tag(it) },
        test: suspend RecentSearches.() -> Unit
    ) {
        val job = SupervisorJob()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) {
            folder.root.resolve("search.preferences_pb")
        }
        try {
            RecentSearches(store, resolve).test()
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test fun persistsOnlySearchInputsAndResolvesCurrentTranslations() = runBlocking {
        val original = Tag("character:rosa", "이전 번역", likeStatus = 2)
        withHistory {
            record(OnlineSearch(listOf(original), "  blue_sky  ", 42))
            record(OnlineSearch())
            record(OnlineSearch(keywords = "   "))
        }
        val current = Tag(original.name, "캐릭터:명희")
        withHistory(resolve = { Tag(it, current.koreanName) }) {
            assertEquals(listOf(OnlineSearch(listOf(current), "blue_sky", 42)), entries.first())
        }
    }

    @Test fun equivalentSearchMovesToFrontWithLatestInputOrder() = runBlocking {
        val a = Tag("character:serena")
        val b = Tag("character:severa")
        withHistory {
            record(OnlineSearch(listOf(a, b), "One Two"))
            val other = OnlineSearch(listOf(a), "one two")
            record(other)
            val latest = OnlineSearch(listOf(b, a), "two   ONE")
            record(latest)
            record(latest)
            assertEquals(listOf(latest, other), entries.first())
        }
    }

    @Test fun keepsFiftyMostRecentAndDistinguishesKeywordPhrasesAndIds() = runBlocking {
        withHistory {
            for (id in 1..51) record(OnlineSearch(gid = id))
            val phrase = OnlineSearch(keywords = "blue_sky")
            val words = OnlineSearch(keywords = "blue sky")
            record(phrase)
            record(words)
            assertEquals(listOf(words, phrase) + (51 downTo 4).map { OnlineSearch(gid = it) }, entries.first())
        }
    }

    @Test fun concurrentSubmissionsDoNotLoseEntries() = runBlocking {
        withHistory {
            coroutineScope {
                repeat(20) { launch { record(OnlineSearch(gid = it % 10 + 1)) } }
            }
            assertEquals((1..10).toList(), entries.first().mapNotNull { it.gid }.sorted())
        }
    }

    @Test fun removeTargetsOnlyTheSelectedConditionsEvenAfterReordering() = runBlocking {
        val first = OnlineSearch(listOf(Tag("character:serena")), "blue sky", 42)
        val other = OnlineSearch(listOf(Tag("character:severa")), "blue sky", 42)
        withHistory(resolve = { Tag(it, "캐릭터:세레나") }) {
            record(first)
            val selected = entries.first().single()
            record(other)
            record(first.copy(gid = 43))
            remove(selected)
            remove(selected)
        }
        withHistory {
            assertEquals(listOf(first.copy(gid = 43), other), entries.first())
        }
    }

    @Test fun clearingPersistsAndReplayingRestoresAllConditions() = runBlocking {
        val combined = OnlineSearch(listOf(Tag("parody:pokemon"), Tag("character:rosa")), "blue_sky", 42)
        withHistory {
            record(combined)
            record(OnlineSearch(keywords = "other"))
            val saved = entries.first().last()
            record(saved)
            assertEquals(combined, entries.first().first())
            assertEquals(2, entries.first().size)
            clear()
            assertEquals(emptyList<OnlineSearch>(), entries.first())
        }
        withHistory {
            assertEquals(emptyList<OnlineSearch>(), entries.first())
            record(combined)
            assertEquals(listOf(combined), entries.first())
        }
    }

    @Test fun favoriteSurvivesRecentRemovalEvictionAndClear() = runBlocking {
        val query = OnlineSearch(listOf(Tag("character:rosa")), "blue_sky", 42)
        withHistory {
            setFavorite(query, true)
            assertEquals(emptyList<OnlineSearch>(), entries.first())
            record(query)
            remove(query)
            assertEquals(listOf(query), favorites.first())
            record(query)
            repeat(50) { record(OnlineSearch(gid = it + 1)) }
            assertEquals(listOf(query), favorites.first())
            clear()
        }
        withHistory(resolve = { Tag(it, "캐릭터:명희") }) {
            val restored = favorites.first().single()
            assertEquals(query.copy(tags = listOf(Tag("character:rosa", "캐릭터:명희"))), restored)
            record(restored)
            setFavorite(restored, false)
            assertEquals(emptyList<OnlineSearch>(), favorites.first())
            assertEquals(listOf(restored), entries.first())
        }
    }

    @Test fun favoriteUsesTheSameKeyAsHistoryAndPreservesDistinctConditions() = runBlocking {
        val tags = listOf(Tag("character:serena"), Tag("parody:pokemon"))
        val original = OnlineSearch(tags, "Blue sky", 42)
        val equivalent = OnlineSearch(tags.reversed(), "sky BLUE", 42)
        val other = original.copy(gid = 43)
        withHistory {
            setFavorite(OnlineSearch(), true)
            setFavorite(original, true)
            setFavorite(other, true)
            setFavorite(equivalent, true)
            assertEquals(listOf(other, original), favorites.first())
            setFavorite(equivalent, false)
            assertEquals(listOf(other), favorites.first())
        }
    }
}
