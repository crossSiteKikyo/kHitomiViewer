package com.example.khitomiviewer

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.AndroidJUnitRunner
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

// The application normally starts a full sync at launch. Keep instrumentation isolated.
class ViewerTestRunner : AndroidJUnitRunner() {
    override fun callApplicationOnCreate(app: Application) {
        if (app !is KHitomiViewerApp) super.callApplicationOnCreate(app)
    }
}

class OnlineListScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun openOnlineAndReturnToLocal() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("online") == "true")
        fun waitFor(matcher: SemanticsMatcher) {
            rule.waitUntil(45000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        }
        waitFor(hasText("온라인"))
        rule.onNodeWithText("온라인").performClick()
        waitFor(hasText("온라인 목록"))
        if (rule.onAllNodes(hasText("확장") and isEnabled()).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithText("확장").performClick()
        }
        val list = rule.onNode(hasScrollToIndexAction())
        fun size() = list.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            .substringAfterLast(" ").removeSuffix("건").toInt()
        rule.waitUntil(45000) { size() >= 20 }
        waitFor(hasContentDescription("thumbnail"))
        val initial = size()
        list.performScrollToIndex(initial)
        rule.waitUntil(45000) { size() > initial }
        rule.onNodeWithContentDescription("온라인 목록 새로고침").performClick()
        rule.waitUntil(45000) { size() == initial }
        rule.onNodeWithText("그리드3").performClick()
        waitFor(hasText("그리드3") and isNotEnabled())
        waitFor(hasContentDescription("thumbnail"))
        rule.onNodeWithText("기존 목록").performClick()
        waitFor(hasText("온라인"))
    }
}
