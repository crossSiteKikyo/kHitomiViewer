package com.example.khitomiviewer

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.AndroidJUnitRunner
import com.example.khitomiviewer.repository.AppRepositories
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

    @Test fun savedListsWorkWithoutCatalogRows() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("library") == "true")
        val repos = AppRepositories.get(rule.activity)
        val users = repos.users
        val id = Int.MAX_VALUE.toLong() + 1
        check(users.export().let { it.galleries.isEmpty() && it.tags.isEmpty() && it.galleryRecords.isNullOrEmpty() })
        fun waitFor(text: String) {
            rule.waitUntil(30000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        }
        fun menu(text: String) {
            rule.onNodeWithContentDescription("메뉴").performClick()
            waitFor(text)
            rule.onNodeWithText(text).performScrollTo().performClick()
        }
        try {
            users.setGallery(id, 2, 100)
            users.read(id, 7)
            users.setTag("artist:local-only-test", 0, 200)
            waitFor("온라인")
            rule.onNodeWithContentDescription("좋아요한 갤러리들").performClick()
            waitFor("gid $id · 마지막 7페이지")
            waitFor("좋아요 해제")
            users.setGallery(id, 0, 300)
            waitFor("결과가 없습니다")
            menu("갤러리 싫어요(차단)")
            waitFor("싫어요 해제")
            menu("기록")
            waitFor("기록 삭제")
            menu("태그 싫어요(차단)")
            waitFor("artist:local-only-test")
            users.setTag("full color", 2, 400)
            rule.onNodeWithContentDescription("좋아요한 태그들").performClick()
            waitFor("사전순")
            rule.waitUntil(30000) {
                rule.onAllNodesWithContentDescription("thumbnail").fetchSemanticsNodes().isNotEmpty()
            }
            rule.onAllNodesWithContentDescription("thumbnail")[0].performClick()
            waitFor("전체 해제")
            waitFor("온라인 목록")
        } finally {
            users.setGallery(id, 1, 0)
            users.clearRecord(id)
            users.setTag("artist:local-only-test", 1, 0)
            users.setTag("full color", 1, 0)
        }
    }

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
        rule.onNodeWithContentDescription("온라인 검색").performClick()
        val field = rule.onAllNodes(hasSetTextAction())[0]
        for (keyword in listOf("full color", "female:glasses")) {
            field.performTextReplacement(keyword)
            val option = hasText(keyword, substring = true) and hasClickAction() and
                !hasSetTextAction() and !hasText("직접 추가", substring = true)
            waitFor(option)
            rule.onAllNodes(option)[0].performClick()
        }
        waitFor(hasText("선택한 태그 모두 포함 (AND) · 2개"))
        rule.onNodeWithText("검색").performClick()
        waitFor(hasText(" AND "))
        rule.waitUntil(45000) { size() > 0 }
        rule.onNodeWithText("랭킹").performClick()
        waitFor(hasText("주간") and isSelected())
        rule.waitUntil(45000) { size() > 0 }
        rule.onNodeWithText(" AND ").assertExists()
        rule.onNodeWithText("전체 해제").performClick()
        rule.onNodeWithText("일간").performClick()
        rule.onNodeWithText("월간").performClick()
        rule.onNodeWithText("연간").performClick()
        waitFor(hasText("연간") and isSelected())
        rule.waitUntil(45000) { size() >= 20 }
        val users = AppRepositories.get(rule.activity).users
        if (InstrumentationRegistry.getArguments().getString("subscriptions") == "true") {
            check(users.export().tags.isEmpty()) { "Use an isolated emulator with no personal tags" }
            rule.onNodeWithText("구독").performClick()
            waitFor(hasText("태그를 길게 눌러", substring = true))
            try {
                users.setTag("full color", 2, 1L)
                waitFor(hasText("좋아요 태그 1개", substring = true))
                rule.waitUntil(45000) { size() >= 20 }
            } finally {
                users.setTag("full color", 1, 0L)
            }
            waitFor(hasText("태그를 길게 눌러", substring = true))
        }
        rule.onNodeWithText("최신순").performClick()
        rule.waitUntil(45000) { size() >= 20 }
        rule.onNodeWithText("기존 목록").performClick()
        waitFor(hasText("온라인"))
    }
}
