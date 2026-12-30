package com.example.khitomiviewer

import android.view.KeyEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.khitomiviewer.repository.AppRepositories
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class OnlineListScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun selectSort(label: String) {
        val sort = hasContentDescription("정렬 기준")
        rule.onNode(sort).performClick()
        rule.onNode(hasText(label) and hasClickAction()).performScrollTo().performClick()
        rule.waitUntil(10000) {
            rule.onAllNodes(sort and hasStateDescription(label)).fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodes(hasText(label) and hasClickAction()).fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithContentDescription("홈").assertIsSelected()
    }

    private fun selectLayout(label: String) {
        val button = hasContentDescription("목록 유형")
        rule.waitUntil(30000) { rule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(button).performClick()
        rule.onNodeWithText(label).performScrollTo().performClick()
        rule.waitUntil(10000) {
            rule.onAllNodes(button and hasStateDescription(label)).fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test fun layoutMenuShowsCurrentChoice() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("online") == "true")
        for (label in listOf("간략히", "그리드2", "그리드3", "그리드4", "그리드5", "확장")) {
            selectLayout(label)
            rule.onNodeWithContentDescription("목록 유형").performClick()
            rule.onNodeWithText(label).assertIsSelected().performClick()
            rule.waitUntil(10000) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty() }
        }
    }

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
            waitFor("최신순")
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
            rule.waitUntil(30000) { rule.onAllNodesWithTag("selected:full color").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("최신순").assertDoesNotExist()
        } finally {
            users.setGallery(id, 1, 0)
            users.clearRecord(id)
            users.setTag("artist:local-only-test", 1, 0)
            users.setTag("full color", 1, 0)
        }
    }

    @Test fun onlinePrefixRanking() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("suggestions") == "true")
        rule.waitUntil(30000) {
            rule.onAllNodesWithContentDescription("온라인 검색").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("온라인 검색").performClick()
        val field = rule.onNode(hasContentDescription("태그 또는 키워드 검색") and hasSetTextAction())
        val options = rule.onAllNodes(SemanticsMatcher("tag suggestion") {
            it.config.getOrNull(SemanticsActions.OnClick)?.label == "검색 조건에 추가"
        })
        for (query in listOf("female", "female:")) {
            field.performTextReplacement(query)
            val expected = kotlinx.coroutines.runBlocking {
                AppRepositories.get(rule.activity).online.suggestTags(query)
            }
            check(expected.isNotEmpty())
            rule.waitUntil(10000) {
                val rows = options.fetchSemanticsNodes()
                rows.size >= expected.size && expected.indices.all { i ->
                    hasText(expected[i], substring = true).matches(rows[i])
                }
            }
        }
    }

    @Test fun selectOnlineSuggestion() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("suggestions") == "true")
        rule.onNodeWithContentDescription("온라인 검색").performClick()
        val field = rule.onNode(hasContentDescription("태그 또는 키워드 검색") and hasSetTextAction())
        // The on-device dictionary only has parody: names, never the site's series: prefix.
        field.performTextReplacement("series:pok")
        val option = hasText("parody:pokemon", substring = true) and hasClickAction()
        rule.waitUntil(10000) { rule.onAllNodes(option).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(option).performClick()
        rule.onNodeWithContentDescription("parody:pokemon 삭제").assertExists()
        field.performTextReplacement("series:pok")
        rule.waitUntil(10000) {
            rule.onAllNodesWithText("parody:dragon poker", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNode(option).assertDoesNotExist()
    }

    @Test fun galleryTagReplacesSearch() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("online") == "true")
        fun waitFor(matcher: SemanticsMatcher) {
            rule.waitUntil(45000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        }
        selectLayout("확장")
        rule.onNodeWithContentDescription("온라인 검색").performClick()
        val field = rule.onNode(hasContentDescription("태그 또는 키워드 검색") and hasSetTextAction())
        field.performTextReplacement("풀 컬러")
        val option = hasText("full color", substring = true) and hasClickAction()
        waitFor(option)
        rule.onAllNodes(option)[0].performClick()
        field.performTextReplacement("여름")
        rule.onNode(hasText("검색") and hasClickAction()).performClick()
        waitFor(hasText("여름"))
        // Even a tag already in the query should start a single-tag search.
        val color = (hasText("풀 컬러") or hasText("full color")) and hasClickAction()
        waitFor(color)
        rule.onAllNodes(color)[0].performClick()
        rule.onNodeWithText("여름").assertDoesNotExist()
        rule.onNodeWithTag("selected:full color").assertExists()
        val other = hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) and !color
        waitFor(other)
        rule.onAllNodes(other)[0].performClick()
        rule.onNodeWithTag("selected:full color").assertDoesNotExist()
        rule.onNodeWithContentDescription("온라인 검색").performClick()
        val selected = SemanticsMatcher("검색창에서 선택한 태그") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("selected:") == true
        }
        rule.onAllNodes(selected and hasAnyAncestor(isDialog())).assertCountEquals(1)
    }

    private fun withCursorMode(test: () -> Unit) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("cursor") == "true")
        val users = AppRepositories.get(rule.activity).users
        check(users.export().let { it.tags.isEmpty() && it.galleries.isEmpty() }) {
            "Use an isolated emulator with no personal data"
        }
        val prefs = PreferenceManager(rule.activity)
        val originalMode = runBlocking { prefs.onlineCursorEnabled.first() }
        val originalLayout = runBlocking { prefs.galleryListUi.first() }
        val originalKeys = runBlocking { prefs.isVolumeKeyPaging.first() }
        val originalSize = runBlocking { prefs.onlinePageSize.first() }
        try {
            selectLayout("확장")
            runBlocking {
                prefs.setOnlinePageSize(25)
                prefs.setVolumeKeyPaging(true)
                prefs.setOnlineCursorEnabled(true)
            }
            waitForPage(1)
            test()
        } finally {
            runBlocking {
                prefs.setOnlineCursorEnabled(originalMode)
                prefs.setGalleryListUi(originalLayout)
                prefs.setOnlinePageSize(originalSize)
                prefs.setVolumeKeyPaging(originalKeys)
            }
        }
    }

    private fun waitForPage(page: Int) {
        rule.waitUntil(60000) {
            rule.onAllNodesWithText("${page}페이지").fetchSemanticsNodes().size == 2 &&
                rule.onAllNodes(hasStateDescription("온라인 목록 25건")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun cursorRange() = rule.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            and hasStateDescription("온라인 목록 25건")
    ).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]

    @Test fun cursorJumpByNumberAndLastPage() = withCursorMode {
        rule.waitUntil(60000) {
            rule.onAllNodes(hasText("끝 >>") and isEnabled()).fetchSemanticsNodes().size == 2
        }
        rule.onAllNodesWithText("1페이지")[0].performClick()
        val field = rule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
        for (invalid in listOf("0", "99999999999")) {
            field.performTextReplacement(invalid)
            rule.onNodeWithText("이동").assertIsNotEnabled()
        }
        field.performTextReplacement("12")
        rule.onNodeWithText("이동").performClick()
        waitForPage(12)
        rule.onAllNodesWithText("< 이전")[0].performClick()
        waitForPage(11)
        rule.onAllNodesWithText("끝 >>")[0].performClick()
        rule.waitUntil(60000) {
            rule.onAllNodesWithText("총 ", substring = true).fetchSemanticsNodes().size == 2 &&
                rule.onAllNodes(hasText("끝 >>") and isNotEnabled()).fetchSemanticsNodes().size == 2
        }
        rule.onAllNodesWithText("다음 >")[0].assertIsNotEnabled()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitForPage(11)
        rule.onAllNodesWithText("끝 >>")[0].performClick()
        rule.waitUntil(60000) {
            rule.onAllNodes(hasText("끝 >>") and isNotEnabled()).fetchSemanticsNodes().size == 2 &&
                rule.onAllNodesWithText("총 ", substring = true).fetchSemanticsNodes().size == 2
        }
        rule.onAllNodesWithText("<< 처음")[0].performClick()
        waitForPage(1)
        rule.onAllNodesWithText("총 ", substring = true).assertCountEquals(2)
    }

    @Test fun backFromLastRestoresFirstPageScroll() = withCursorMode {
        rule.waitUntil(60000) {
            rule.onAllNodes(hasText("끝 >>") and isEnabled()).fetchSemanticsNodes().size == 2
        }
        rule.onNodeWithContentDescription("bottom").performClick()
        rule.waitUntil(5000) { cursorRange().let { it.value() > 0f && it.value() == it.maxValue() } }
        val saved = cursorRange().value()
        rule.onAllNodesWithText("끝 >>")[1].performClick()
        rule.waitUntil(60000) {
            rule.onAllNodesWithText("총 ", substring = true).fetchSemanticsNodes().size == 2 &&
                rule.onAllNodes(hasText("끝 >>") and isNotEnabled()).fetchSemanticsNodes().size == 2
        }
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitForPage(1)
        rule.waitUntil(5000) { cursorRange().value() == saved }
    }

    @Test fun cursorScrollButtonsAndVolumeKeys() = withCursorMode {
        fun press(code: Int) = rule.runOnIdle {
            check(rule.activity.onKeyDown(code, KeyEvent(KeyEvent.ACTION_DOWN, code)))
        }
        rule.onNodeWithContentDescription("bottom").performClick()
        rule.waitUntil(5000) { cursorRange().let { it.value() > 0f && it.value() == it.maxValue() } }
        val bottom = cursorRange().value()
        press(KeyEvent.KEYCODE_VOLUME_DOWN)
        waitForPage(2)
        check(cursorRange().value() == 0f)
        press(KeyEvent.KEYCODE_VOLUME_UP)
        waitForPage(1)
        check(cursorRange().value() == bottom)
        rule.onNodeWithContentDescription("top").performClick()
        rule.waitUntil(5000) { cursorRange().value() == 0f }
    }

    @Test fun backTraversesSearchThenOriginalCursorPages() = withCursorMode {
        fun advanceToThirdPage() {
            for (page in 2..3) {
                rule.onAllNodesWithText("다음 >")[0].performClick()
                waitForPage(page)
            }
        }
        advanceToThirdPage()
        rule.onNodeWithContentDescription("bottom").performClick()
        rule.waitUntil(5000) { cursorRange().value() > 0f }
        val saved = cursorRange().value()
        rule.onNodeWithContentDescription("온라인 검색").performClick()
        rule.onNode(hasContentDescription("태그 또는 키워드 검색") and hasSetTextAction()).performTextReplacement("풀 컬러")
        val option = hasText("full color", substring = true) and hasClickAction()
        rule.waitUntil(10000) { rule.onAllNodes(option).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(option)[0].performClick()
        rule.onNode(hasText("검색") and hasClickAction()).performClick()
        waitForPage(1)
        advanceToThirdPage()
        for ((index, page) in listOf(2, 1, 3, 2, 1).withIndex()) {
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            waitForPage(page)
            val tag = rule.onNodeWithTag("selected:full color")
            if (index < 2) tag.assertExists() else tag.assertDoesNotExist()
            if (index == 2) check(cursorRange().value() == saved)
        }
    }

    @Test fun bottomBarRestoresLoadedListsAndScroll() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("subscriptions") == "true")
        val users = AppRepositories.get(rule.activity).users
        check(users.export().tags.isEmpty()) { "Use an isolated emulator with no personal tags" }
        val list = rule.onNode(hasScrollToIndexAction())
        fun size() = list.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            .substringAfterLast(" ").removeSuffix("건").toInt()
        fun position() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        fun select(tab: String) {
            val button = if (tab == "구독") "구독" else "홈"
            val item = rule.onNodeWithContentDescription(button)
            if (!item.fetchSemanticsNode().config[SemanticsProperties.Selected]) item.performClick()
            item.assertIsSelected()
            if (button == "홈") selectSort(tab)
        }
        try {
            users.setTag("full color", 2, 1L)
            selectLayout("확장")
            val tabs = listOf("최신순", "구독", "인기순 (일간)", "인기순 (주간)", "인기순 (월간)", "인기순 (연간)")
            val saved = tabs.mapIndexed { index, tab ->
                select(tab)
                rule.waitUntil(45000) { size() >= 20 }
                val first = size()
                list.performScrollToIndex(first)
                rule.waitUntil(45000) { size() >= first + 20 }
                list.performScrollToIndex(3 + index * 3)
                list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 50f) }
                check(position() > 0f)
                size() to position()
            }
            for (index in listOf(3, 0, 4, 1, 2, 5, 0)) {
                select(tabs[index])
                val (count, scroll) = saved[index]
                org.junit.Assert.assertEquals(count, size())
                org.junit.Assert.assertEquals(scroll, position(), 0.001f)
                if (index >= 2) {
                    list.performScrollToIndex(count)
                    rule.waitUntil(45000) { size() > count }
                }
            }
            val count = size()
            list.performScrollToIndex(count)
            rule.waitUntil(45000) { size() > count }
            // Re-selecting the visible tab refreshes just that list from the top.
            for (button in listOf("홈", "구독")) {
                val item = rule.onNodeWithContentDescription(button)
                if (button == "구독") item.performClick()
                item.assertIsSelected()
                check(position() > 0f)
                val before = size()
                item.performClick()
                rule.waitUntil(45000) { position() == 0f && size() in 20 until before }
            }
        } finally {
            users.setTag("full color", 1, 0L)
        }
    }

    @Test fun bottomBarKeepsSearch() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("online") == "true")
        rule.waitUntil(30000) {
            rule.onAllNodesWithContentDescription("온라인 검색").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("홈").assertIsSelected()
        rule.onNodeWithContentDescription("온라인 검색").performClick()
        val field = rule.onNode(hasContentDescription("태그 또는 키워드 검색") and hasSetTextAction())
        field.performTextReplacement("풀 컬러")
        val option = hasText("full color", substring = true) and hasClickAction()
        rule.waitUntil(10000) { rule.onAllNodes(option).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(option)[0].performClick()
        val keyword = "여름".repeat(30)
        field.performTextReplacement(keyword)
        rule.onNode(hasText("검색") and hasClickAction()).performClick()
        rule.onNodeWithContentDescription("랭킹").assertDoesNotExist()
        selectSort("인기순 (주간)")
        for (target in listOf("구독", "홈")) {
            if (target == "홈") {
                rule.onNodeWithContentDescription("좋아요한 태그들").performClick()
                rule.onNodeWithContentDescription("좋아요한 태그들").assertIsSelected()
            }
            rule.onNodeWithContentDescription(target).performClick()
            rule.onNodeWithContentDescription(target).assertIsSelected()
            rule.waitUntil(10000) {
                rule.onAllNodesWithTag("selected:full color").fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithText(if (target == "홈") "인기순 (주간)" else "구독").assertDoesNotExist()
            rule.onNodeWithContentDescription("뒤로").assertDoesNotExist()
            rule.onNodeWithContentDescription("온라인 목록 새로고침").assertDoesNotExist()
            val conditions = rule.onNode(hasScrollAction() and hasAnyDescendant(hasText(keyword)))
            val search = rule.onNodeWithContentDescription("온라인 검색")
            val position = search.getUnclippedBoundsInRoot()
            rule.onNodeWithTag("selected:full color").performScrollTo()
            rule.waitForIdle()
            rule.onNode(
                hasAnyAncestor(hasTestTag("selected:full color")) and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
                useUnmergedTree = true
            ).assertIsDisplayed()
            conditions.performTouchInput { swipeLeft() }
            rule.waitForIdle()
            check(conditions.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].value() > 0f)
            rule.onNodeWithText(keyword).assertIsDisplayed()
            org.junit.Assert.assertEquals(position, search.getUnclippedBoundsInRoot())
            rule.onNodeWithContentDescription("목록 유형").assertIsDisplayed()
            if (target == "홈") rule.onNodeWithContentDescription("정렬 기준").assertIsDisplayed()
            else rule.onNodeWithContentDescription("정렬 기준").assertDoesNotExist()
        }
    }

    @Test fun defaultOnlineAndKoreanSearch() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("online") == "true")
        fun waitFor(matcher: SemanticsMatcher) {
            rule.waitUntil(45000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        }
        waitFor(hasText("최신순"))
        selectLayout("확장")
        val list = rule.onNode(hasScrollToIndexAction())
        fun size() = list.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            .substringAfterLast(" ").removeSuffix("건").toInt()
        rule.waitUntil(45000) { size() >= 20 }
        waitFor(hasContentDescription("thumbnail"))
        val initial = size()
        list.performScrollToIndex(initial)
        rule.waitUntil(45000) { size() > initial }
        rule.onNodeWithContentDescription("온라인 목록 새로고침").assertDoesNotExist()
        list.performScrollToIndex(0)
        list.performTouchInput { swipeDown() }
        rule.waitUntil(45000) { size() == initial }
        selectLayout("그리드3")
        waitFor(hasContentDescription("thumbnail"))
        rule.onNodeWithContentDescription("온라인 검색").performClick()
        val field = rule.onNode(hasContentDescription("태그 또는 키워드 검색") and hasSetTextAction())
        val prefix = rule.onNode(hasText("artist:") and hasClickAction() and !hasSetTextAction())
        prefix.assertDoesNotExist()
        field.performClick()
        rule.onNodeWithText("female:").assertIsDisplayed()
        prefix.assertIsDisplayed().performClick()
        field.assert(hasText("artist:")).assertIsFocused()
        prefix.assertDoesNotExist()
        rule.onNodeWithContentDescription("검색어 지우기").performClick()
        prefix.assertExists()
        val gid = rule.onNode(hasContentDescription("갤러리 번호 (gid)") and hasSetTextAction())
        val toggleGid = rule.onNodeWithText("# 번호검색")
        gid.assertDoesNotExist()
        toggleGid.performClick()
        gid.assertIsFocused().performTextReplacement("1234567")
        toggleGid.performClick()
        gid.assertDoesNotExist()
        toggleGid.performClick()
        gid.assert(hasText("1234567"))
        rule.onNodeWithText("초기화").performClick()
        gid.assertDoesNotExist()
        prefix.assertDoesNotExist()
        field.performClick()
        rule.onNodeWithText("artist:").assertIsDisplayed()
        rule.onNodeWithText("female:").assertIsDisplayed().performClick()
        field.assert(hasText("female:")).assertIsFocused()
        field.performTextReplacement(" ")
        prefix.assertDoesNotExist()
        field.performTextReplacement("여름")
        prefix.assertDoesNotExist()
        rule.onNode(hasText("검색") and hasClickAction()).performClick()
        waitFor(hasText("여름"))
        rule.waitUntil(45000) { size() >= 20 }
        rule.onNodeWithContentDescription("온라인 검색").performClick()
        field.assert(hasText("여름"))
        rule.onNodeWithContentDescription("검색어 지우기").performClick()
        fun selectTag(keyword: String, canonical: String) {
            field.performTextReplacement(keyword)
            val option = hasText(canonical, substring = true) and hasClickAction() and
                !hasSetTextAction() and !hasText("직접 추가", substring = true)
            waitFor(option)
            rule.onNodeWithText("추천 태그").assertDoesNotExist()
            rule.onAllNodes(option)[0].performClick()
        }
        selectTag("풀 컬러", "full color")
        waitFor(hasContentDescription("full color 삭제"))
        field.performTextReplacement("여름")
        field.performImeAction()
        waitFor(hasText("여름"))
        rule.waitUntil(45000) { size() > 0 }
        rule.onNodeWithText("여름").assertHasNoClickAction()
        rule.onNodeWithContentDescription("온라인 검색").performClick()
        rule.onNodeWithContentDescription("검색어 지우기").performClick()
        rule.onNode(hasText("검색") and hasClickAction()).performClick()
        rule.waitUntil(45000) { size() >= 20 }
        rule.onNodeWithContentDescription("온라인 검색").performClick()
        selectTag("여성:안경", "female:glasses")
        waitFor(hasContentDescription("female:glasses 삭제"))
        rule.onNode(hasText("검색") and hasClickAction()).performClick()
        val glasses = hasTestTag("selected:female:glasses")
        waitFor(glasses)
        rule.onNode(glasses).performScrollTo().assertHasNoClickAction().performTouchInput { click() }
        rule.onNodeWithContentDescription("female:glasses 삭제").assertDoesNotExist()
        rule.onNodeWithText("전체 해제").assertDoesNotExist()
        rule.onNodeWithText(" AND ").assertDoesNotExist()
        rule.onNode(glasses).performTouchInput { longClick() }
        waitFor(hasText("태그 상태 변경"))
        val users = AppRepositories.get(rule.activity).users
        val testSubscriptions = InstrumentationRegistry.getArguments().getString("subscriptions") == "true"
        if (testSubscriptions) {
            check(users.export().tags.isEmpty()) { "Use an isolated emulator with no personal tags" }
            try {
                rule.onNodeWithText("좋아요").performClick()
                waitFor(glasses and hasContentDescription("좋아요"))
                rule.onNode(glasses).performTouchInput { longClick() }
                rule.onNodeWithText("좋아요").assertIsNotEnabled()
                rule.onNodeWithText("상태 없음").performClick()
                waitFor(glasses and !hasContentDescription("좋아요"))
            } finally {
                users.setTag("female:glasses", 1, 0L)
            }
        } else {
            rule.onNodeWithText("닫기").performClick()
        }
        rule.waitUntil(45000) { size() > 0 }
        selectSort("인기순 (주간)")
        rule.waitUntil(45000) { size() > 0 }
        rule.onNode(glasses).assertExists()
        rule.onNodeWithTag("selected:full color").assertExists()
        rule.onNodeWithText(" AND ").assertDoesNotExist()
        rule.onNodeWithContentDescription("온라인 검색").performClick()
        rule.onNodeWithContentDescription("female:glasses 삭제").performScrollTo()
        rule.onNode(glasses and hasAnyAncestor(isDialog())).performTouchInput { click(percentOffset(0.25f, 0.5f)) }
        rule.onNodeWithContentDescription("female:glasses 삭제").assertExists()
        rule.onNodeWithContentDescription("female:glasses 삭제").performTouchInput { click() }
        rule.onNodeWithContentDescription("female:glasses 삭제").assertDoesNotExist()
        rule.onNodeWithContentDescription("full color 삭제").assertExists()
        rule.onNodeWithText("초기화").performClick()
        rule.onNode(hasText("검색") and hasClickAction()).performClick()
        selectSort("인기순 (일간)")
        selectSort("인기순 (월간)")
        selectSort("인기순 (연간)")
        rule.waitUntil(45000) { size() >= 20 }
        if (testSubscriptions) {
            check(users.export().tags.isEmpty()) { "Use an isolated emulator with no personal tags" }
            rule.onNodeWithContentDescription("구독").performClick()
            waitFor(hasText("태그를 길게 눌러", substring = true))
            rule.onNodeWithContentDescription("뒤로").assertDoesNotExist()
            rule.onNodeWithText("좋아요 태그 0개").assertExists()
            try {
                users.setTag("full color", 2, 1L)
                waitFor(hasText("좋아요 태그 1개"))
                rule.waitUntil(45000) { size() >= 20 }
            } finally {
                users.setTag("full color", 1, 0L)
            }
            waitFor(hasText("태그를 길게 눌러", substring = true))
        }
        rule.onNodeWithContentDescription("홈").performClick()
        rule.waitUntil(45000) { size() >= 20 }
        rule.onNodeWithText("기존 목록").assertDoesNotExist()
    }
}
