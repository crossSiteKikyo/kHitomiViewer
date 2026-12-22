package com.example.khitomiviewer.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbnailUrlTest {
  private val hash = "a".repeat(61) + "123"
  private val path = "webpbigtn/3/12/$hash.webp"
  private val cdn = "tn.gold-usergeneratedcontent.net"
  private val legacy = "https://tn.hitomi.la/$path"
  private val routes = listOf(0x312.toString())

  @Test
  fun cdnUrlsKeepTheirHostAndRespectTheRequestedFormat() {
    for (host in listOf(cdn, "a$cdn", "b$cdn")) {
      val url = "https://$host/$path"
      assertEquals(url, decodeThumbnail(url, routes, "b", "a", false))
      assertEquals("https://$host/avifbigtn/3/12/$hash.avif", decodeThumbnail(url, routes, "b", "a", true))
    }
  }

  @Test
  fun legacyUrlsUseTheCurrentRoutingTableAndServerLetters() {
    assertEquals("https://a$cdn/$path", decodeThumbnail(legacy, emptyList(), "b", "a", false))
    assertEquals("https://b$cdn/$path", decodeThumbnail(legacy, routes, "b", "a", false))
    assertEquals("https://a$cdn/avifbigtn/3/12/$hash.avif", decodeThumbnail(legacy, routes, "a", "b", true))
  }

  @Test
  fun missingHashLeavesFallbackUrlsUntouched() {
    for (url in listOf("", "https://tn.hitomi.la/fallback.webp", "https://$cdn/fallback.webp")) {
      assertEquals(url, decodeThumbnail(url, routes, "b", "a", true))
    }
  }
}
