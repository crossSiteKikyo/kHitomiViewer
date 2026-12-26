package com.example.khitomiviewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.khitomiviewer.ui.MangaPreviewGrid
import com.example.khitomiviewer.viewmodel.GalleryPreviewFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MangaPreviewTest {
    @get:Rule val rule = createComposeRule()

    @Test fun opensAtCurrentRowAndComposesOnlyNearbyThumbnails() {
        val pages = List(300) { GalleryPreviewFile("page$it", false, 100, 140) }
        val composed = mutableSetOf<String>()
        var selected = -1
        rule.setContent {
            Box(Modifier.size(300.dp)) {
                MangaPreviewGrid(pages, currentPage = 151, onSelect = { selected = it }) { file ->
                    SideEffect { composed.add(file.hash) }
                }
            }
        }
        rule.onNodeWithText("152").assertIsSelected().assertIsDisplayed()
        rule.onNodeWithText("1").assertDoesNotExist()
        rule.onNodeWithText("300").assertDoesNotExist()
        fun top(label: String) = rule.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.top
        assertEquals(top("151"), top("153"), 1f)
        assertTrue(top("154") > top("153"))
        val grid = rule.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot
        assertEquals(grid.left, rule.onNodeWithText("151").fetchSemanticsNode().boundsInRoot.left, 1f)
        assertEquals(grid.right, rule.onNodeWithText("153").fetchSemanticsNode().boundsInRoot.right, 1f)
        rule.runOnIdle { assertTrue(composed.size in 3..30) }
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(299)
        rule.onNodeWithText("300").performClick()
        rule.runOnIdle {
            assertEquals(299, selected)
            assertTrue(composed.size < pages.size)
        }
    }
}
