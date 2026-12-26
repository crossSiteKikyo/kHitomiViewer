package com.example.khitomiviewer

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.khitomiviewer.ui.AutoPlayOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class AutoPlayDialogTest {
    @get:Rule val rule = createComposeRule()

    @Test fun presetsAndStepsShareTheEditableInterval() {
        var started: AutoPlaySettings? = null
        rule.setContent {
            AutoPlayOptions(AutoPlaySettings(), onDismiss = {}, onStart = { started = it })
        }
        val input = rule.onNode(hasSetTextAction())
        val plus = rule.onNodeWithContentDescription("0.1초 증가")
        val minus = rule.onNodeWithContentDescription("0.1초 감소")
        rule.onNodeWithText("10초").assertIsSelected()
        rule.onNodeWithText("30초").performClick()
        plus.assertIsNotEnabled()
        minus.performClick()
        input.assertTextContains("29.9")
        input.performTextReplacement("0.9")
        rule.onNodeWithText("시작").assertIsNotEnabled()
        input.performTextReplacement("1")
        minus.assertIsNotEnabled()
        rule.onNodeWithText("5초").performClick()
        plus.performClick()
        input.assertTextContains("5.1")
        rule.onNodeWithText("반복").performClick()
        rule.runOnIdle { assertNull(started) }
        rule.onNodeWithText("시작").performClick()
        rule.runOnIdle { assertEquals(AutoPlaySettings(51, true), started) }
    }
}
