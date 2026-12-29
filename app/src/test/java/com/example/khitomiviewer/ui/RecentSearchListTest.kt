package com.example.khitomiviewer.ui

import com.example.khitomiviewer.repository.online.OnlineSearch
import com.example.khitomiviewer.room.entity.Tag
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSearchListTest {
    @Test fun onlyDifferentTagsWithTheSameTranslationNeedOriginalNames() {
        val first = OnlineSearch(listOf(Tag("character:serena", "캐릭터:세레나")))
        val second = OnlineSearch(listOf(Tag("character:severa", "캐릭터:세레나")))
        val repeated = first.copy(gid = 42)
        assertEquals(emptySet<String>(), ambiguousTagNames(listOf(first, repeated)))
        val ambiguous = ambiguousTagNames(listOf(first, second, repeated))
        assertEquals("캐릭터:세레나 (character:serena)", first.historyLabel(true, ambiguous))
        assertEquals("캐릭터:세레나 (character:severa)", second.historyLabel(true, ambiguous))
    }

    @Test fun labelsIncludeAllConditionsInTheCurrentLanguage() {
        val query = OnlineSearch(
            listOf(Tag("character:rosa", "캐릭터:명희"), Tag("artist:example")), "blue sky", 42
        )
        assertEquals("캐릭터:명희 · artist:example · “blue sky” · #42", query.historyLabel(true))
        assertEquals("character:rosa · artist:example · “blue sky” · #42", query.historyLabel(false))
        assertEquals("“42”", OnlineSearch(keywords = "42").historyLabel(true))
        assertEquals("#42", OnlineSearch(gid = 42).historyLabel(true))
    }
}
