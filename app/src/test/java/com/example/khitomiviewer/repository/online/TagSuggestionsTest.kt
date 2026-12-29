package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.api.HitomiApi
import com.example.khitomiviewer.api.newHttpClient
import com.example.khitomiviewer.room.entity.Tag
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TagSuggestionsTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun sitePaths() {
        assertEquals("/series/p/o/k.json", suggestionUrl("패러디: Pok")?.encodedPath)
        assertEquals("/female/g/l.json", suggestionUrl("여성:gl")?.encodedPath)
        assertEquals("/global/a/_/b/slash/dot/%23.json", suggestionUrl("a b/.#")?.encodedPath)
        assertEquals("/global/f/e/m/a/l/e.json", suggestionUrl("female")?.encodedPath)
        assertEquals("/female.json", suggestionUrl("female:")?.encodedPath)
        assertEquals("/female.json", suggestionUrl("여성: ")?.encodedPath)
        assertEquals("/artist.json", suggestionUrl("artist:")?.encodedPath)
        assertEquals("/series.json", suggestionUrl("parody:")?.encodedPath)
        assertNull(suggestionUrl("  "))
        assertNull(suggestionUrl("unknown:foo"))
    }

    @Test fun mergesTranslatedAndOnlineTagsWithoutDuplicates() {
        val names = parseSuggestions("""[["full color",9,"tag"],["pokemon",8,"series"],
            ["glasses",7,"female"],["korean",6,"language"],["new",5,"artist"]]""".encodeToByteArray())
        assertEquals(listOf("full color", "parody:pokemon", "female:glasses", "artist:new"), names)
        val local = listOf(Tag("local z"), Tag("artist:new"), Tag("full color", "풀 컬러"),
            Tag("female:glasses"), Tag("local a"))
        val merged = mergeSuggestions(local, names.map { Tag(it) }, listOf(Tag("female:glasses")), "f")
        assertEquals(listOf(Tag("full color", "풀 컬러"), Tag("parody:pokemon"), Tag("artist:new"),
            Tag("local z"), Tag("local a")), merged)
    }

    @Test fun onlineRankingTakesPriorityAtTheDisplayLimit() {
        val remote = List(26) { Tag("remote $it") }
        val local = listOf(Tag("local"), remote.last())
        assertEquals(remote.take(25), mergeSuggestions(local, remote, emptyList(), "rem"))
        assertEquals(local, mergeSuggestions(local, emptyList(), emptyList(), "rem"))
    }

    @Test fun mixedPrefixesAndNames() {
        val dictionary = TagDictionary(listOf("female:glasses", "artist:pikachu"), mapOf(
            "character:pikachu" to "캐릭터:피카츄", "parody:pokemon" to "패러디:포켓몬스터",
            "female:glasses" to "여성:안경", "male:glasses" to "남성:안경"
        ))
        fun names(input: String) = dictionary.search(input, emptySet(),
            extra = sequenceOf("female:glass", "male:glass", "male:glass")).map { it.name }
        for (input in listOf("캐릭터: 피카츄", "character:피카츄", "캐릭터: PIKACHU", "CHARACTER:  pika")) {
            assertEquals(input, listOf("character:pikachu"), names(input))
        }
        assertEquals(listOf("parody:pokemon"), names("parody:포켓몬스터"))
        assertEquals(listOf("female:glasses"), names("female:안경"))
        assertEquals(listOf("male:glasses", "male:glass"), names("남성:"))
        assertEquals(listOf("male:glass", "male:glasses"), names("male:glass"))
    }

    @Test fun exactAndTranslatedMatchesSurviveServerRanking() {
        val translations = mapOf("character:long" to "캐릭터:세레나 아키",
            "character:serena" to "캐릭터:세레나", "character:severa" to "캐릭터:세레나")
        val dictionary = TagDictionary(emptyList(), translations)
        val local = dictionary.search("세레나", emptySet())
        val remote = List(26) { Tag("character:remote $it") }
        val merged = mergeSuggestions(local, remote, emptyList(), "character:세레나")
        assertEquals(listOf("character:serena", "character:severa", "character:long"),
            merged.take(3).map { it.name })
        assertEquals(25, merged.size)
        assertEquals(local.first(), mergeSuggestions(local, remote, emptyList(), "serena").first())
        assertEquals(listOf(local[1], local[2]), mergeSuggestions(local,
            listOf(Tag("artist:serena"), Tag("character:severa")), listOf(local.first()), "캐릭터:세레나"))
    }

    @Test fun failedResponsesAreNotCached() = runBlocking {
        var calls = 0
        val repo = OnlineRepository(OnlineCache(folder.root), fetchSuggestions = {
            when (++calls) {
                1 -> throw OnlineHttpException(404)
                2 -> "invalid".encodeToByteArray()
                else -> """[["glasses",2,"female"]]""".encodeToByteArray()
            }
        }) { error("Wrong endpoint") }
        assertTrue(runCatching { repo.suggestTags("glass") }.exceptionOrNull() is OnlineHttpException)
        assertTrue(runCatching { repo.suggestTags("glass") }.exceptionOrNull() is InvalidResponse)
        repeat(2) { assertEquals(listOf("female:glasses"), repo.suggestTags("glass")) }
        assertEquals(3, calls)
    }

    @Test fun liveOnlineSuggestions() {
        assumeTrue(System.getenv("KHITOMI_LIVE") == "1")
        val client = newHttpClient()
        try {
            val repo = OnlineRepository(HitomiApi(client), folder.root)
            runBlocking {
                assertTrue("female:glasses" in repo.suggestTags("glass"))
                assertTrue("parody:pokemon" in repo.suggestTags("패러디:pok"))
            }
        } finally {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }
}
