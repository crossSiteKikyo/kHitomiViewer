package com.example.khitomiviewer

import org.junit.Assert.assertEquals
import org.junit.Test

class MangaViewModeTest {
    @Test fun restoresExistingHorizontalDirections() {
        assertEquals(MangaViewMode.LEFT_TO_RIGHT, MangaViewMode.fromSettings("swipe", false))
        assertEquals(MangaViewMode.RIGHT_TO_LEFT, MangaViewMode.fromSettings("swipe", true))
    }

    @Test fun restoresEveryModeRegardlessOfPreviousDirection() {
        for (previousRtl in listOf(false, true)) {
            assertEquals(MangaViewMode.SCROLL, MangaViewMode.fromSettings("scroll", previousRtl))
            assertEquals(MangaViewMode.VERTICAL, MangaViewMode.fromSettings("swipeVertical", previousRtl))
            for (mode in MangaViewMode.entries) {
                assertEquals(mode, MangaViewMode.fromSettings(mode.method, mode.rtl ?: previousRtl))
            }
        }
    }
}
