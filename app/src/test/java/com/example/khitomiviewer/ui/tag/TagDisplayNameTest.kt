package com.example.khitomiviewer.ui.tag

import com.example.khitomiviewer.room.entity.Tag
import org.junit.Assert.assertEquals
import org.junit.Test

class TagDisplayNameTest {
  @Test fun eachContextUsesItsOwnFormat() {
    val tag = Tag("character:rosa", "캐릭터:명희")
    assertEquals("명희", tag.galleryDisplayName(true))
    assertEquals("캐릭터:명희", tag.displayName(true))
    assertEquals("캐릭터:명희 (character:rosa)", tag.suggestionDisplayName(true))
    assertEquals("character:rosa (캐릭터:명희)", tag.suggestionDisplayName(false))
  }

  @Test fun galleryOnlyRemovesTheLeadingCategory() {
    assertEquals("A:B", Tag("parody:a:b", "패러디:A:B").galleryDisplayName(true))
    assertEquals("장소:온천", Tag("location:onsen", "장소:온천").galleryDisplayName(true))
    assertEquals("example", Tag("artist:example", "작가:예시").galleryDisplayName(true))
    assertEquals("glasses", Tag("male:glasses", " ").galleryDisplayName(true))
  }
}
