package com.example.khitomiviewer.ui.tag

import com.example.khitomiviewer.room.entity.Tag

internal val Tag.translation: String?
  get() {
    if (name.startsWith("artist:") || name.startsWith("group:")) return null
    return koreanName?.takeIf { it.isNotBlank() }
  }

internal fun Tag.displayName(korean: Boolean): String =
  if (korean) translation ?: name else name

// 작품 화면에서 분류가 따로 표시되는 태그만 접두어를 생략한다.
internal fun Tag.galleryDisplayName(korean: Boolean): String {
  val label = displayName(korean)
  return when (name.substringBefore(':', "")) {
    "artist", "group", "parody", "character", "male", "female" -> label.substringAfter(':')
    else -> label
  }
}

internal fun Tag.suggestionDisplayName(korean: Boolean): String {
  val translated = translation ?: return name
  return if (korean) "$translated ($name)" else "$name ($translated)"
}
