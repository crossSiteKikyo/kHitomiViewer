package com.example.khitomiviewer.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class GalleryThumbnailTest {
    @Test
    fun limitsHeightToTwiceTheCellWidth() {
        val width = 120f
        assertEquals(240f, width / boundedThumbnailRatio(1f / 3f), 0.001f)
        assertEquals(240f, width / boundedThumbnailRatio(1f / 2f), 0.001f)
        assertEquals(160f, width / boundedThumbnailRatio(3f / 4f), 0.001f)
        assertEquals(80f, width / boundedThumbnailRatio(3f / 2f), 0.001f)
    }
}
