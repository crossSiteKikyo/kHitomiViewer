package com.example.khitomiviewer.repository.online

import com.example.khitomiviewer.ui.tag.galleryDisplayName
import com.example.khitomiviewer.room.entity.Tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TagDictionaryAssetsTest {
    private val assets = File("src/main/assets")
    private val dictionary = TagDictionary.load { assets.resolve(it).inputStream() }

    @Test fun bundledTranslationsKeepOriginalSearchKeys() {
        val examples = mapOf(
            "male:glasses" to "남성:안경",
            "female:glasses" to "여성:안경",
            "full color" to "풀 컬러",
            "parody:pokemon" to "패러디:포켓몬스터",
            "character:pikachu" to "캐릭터:피카츄"
        )
        for ((name, translation) in examples) {
            val tag = dictionary.search(translation, emptySet()).first()
            assertEquals(name, tag.name)
            assertEquals(translation, tag.koreanName)
            assertEquals(name.substringAfter(':'), tag.galleryDisplayName(false))
            assertEquals(translation.substringAfter(':'), tag.galleryDisplayName(true))
            assertEquals(setOf(name), OnlineSearch(tags = listOf(tag)).names)
        }
    }

    @Test fun translationOnlyNamesAndHomonymsRemainSelectable() {
        assertFalse(assets.resolve("tag_names.txt").readLines().contains("character:miriam"))
        assertEquals("character:miriam", dictionary.search("character: 미모사", emptySet()).first().name)
        val names = dictionary.search("캐릭터: 세레나", emptySet()).map { it.name }
        assertTrue(names.containsAll(listOf("character:serena", "character:severa")))
        val remaining = dictionary.search("세레나", setOf("character:serena")).map { it.name }
        assertTrue("character:severa" in remaining)
        assertFalse("character:serena" in remaining)
    }

    @Test fun identicalTranslationsDoNotMixSubscriptionsAndBlocks() {
        val liked = dictionary.tag("character:serena")
        val blocked = dictionary.tag("character:severa")
        assertEquals(liked.koreanName, blocked.koreanName)
        val saved = mapOf(
            liked.name to Tag(liked.name, likeStatus = 2),
            blocked.name to Tag(blocked.name, likeStatus = 0)
        )
        val home = FeedPreferences(emptyMap(), saved, emptyMap())
        val subscriptions = home.forMode(FeedMode.SUBSCRIPTIONS)
        assertTrue(home.acceptsTags(listOf(liked.name)))
        assertFalse(home.acceptsTags(listOf(blocked.name)))
        assertTrue(subscriptions.acceptsTags(listOf(liked.name)))
        assertFalse(subscriptions.acceptsTags(listOf(blocked.name)))
    }
}
