package com.yomu.app.ui.theme

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Back, the title and the screen's action stay in view however far the body scrolls (#629). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
class PaperScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `Back, the title and the action stay on screen at the end of a long list`() {
        val list = LazyListState()
        compose.setContent {
            YomuTheme {
                PaperScreen("Recent", list, onBack = {}, action = { Clear() }) {
                    LazyColumn(Modifier.fillMaxSize(), state = list) { items(ROWS) { BodyRow(it) } }
                }
            }
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(ROWS - 1)
        compose.onNodeWithText("Row ${ROWS - 1}").assertIsDisplayed()
        assertHeaderInView("Recent", action = "Clear")
    }

    @Test
    fun `Back and the title stay on screen at the end of a long column`() {
        val scroll = ScrollState(0)
        compose.setContent { YomuTheme { ColumnScreen("Settings", scroll) } }
        compose.onNodeWithText("Row ${ROWS - 1}").performScrollTo()
        compose.onNodeWithText("Row ${ROWS - 1}").assertIsDisplayed()
        assertHeaderInView("Settings", action = null)
    }

    @Test
    fun `the title shrinks once the body scrolls and grows back at the top`() {
        val scroll = ScrollState(0)
        compose.setContent { YomuTheme { ColumnScreen("Settings", scroll) } }
        val atRest = titleHeight()
        compose.onNodeWithText("Row ${ROWS / 2}").performScrollTo()
        compose.waitForIdle()
        val scrolled = titleHeight()
        assertTrue("scrolled $scrolled, at rest $atRest", scrolled < atRest)
        compose.runOnIdle { runBlocking { scroll.scrollTo(0) } }
        compose.waitForIdle()
        assertEquals(atRest, titleHeight())
    }

    /** A header that got shorter would hand its height to the body, which could then fit, scroll back and grow it again. */
    @Test
    fun `the body starts at the same place when the title shrinks`() {
        val scroll = ScrollState(0)
        compose.setContent { YomuTheme { ColumnScreen("Settings", scroll) } }
        val atRest = compose.onNodeWithTag(BODY).getBoundsInRoot().top
        compose.onNodeWithText("Row ${ROWS / 2}").performScrollTo()
        compose.waitForIdle()
        assertEquals(atRest, compose.onNodeWithTag(BODY).getBoundsInRoot().top)
    }

    @Test
    fun `a title that wraps at rest keeps the body in place as it shrinks to one line`() {
        val scroll = ScrollState(0)
        compose.setContent { YomuTheme { ColumnScreen(LONG_TITLE, scroll) } }
        assertTrue("the title should wrap at rest", titleLayout(LONG_TITLE).lineCount > 1)
        val atRest = compose.onNodeWithTag(BODY).getBoundsInRoot().top
        compose.onNodeWithText("Row ${ROWS / 2}").performScrollTo()
        compose.waitForIdle()
        assertEquals(1, titleLayout(LONG_TITLE).lineCount)
        assertEquals(atRest, compose.onNodeWithTag(BODY).getBoundsInRoot().top)
    }

    @Test
    fun `the title is announced as a heading`() {
        compose.setContent { YomuTheme { ColumnScreen("Settings", ScrollState(0)) } }
        compose.onNode(hasText("Settings") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
    }

    @Test
    @Config(fontScale = 1.3f)
    fun `at 1·3x font size nothing in the header is clipped, at rest or scrolled`() = assertHeaderFitsAtRestAndScrolled()

    /** Compose barely grows a headline at 1.3x, so 2x is where a header that can't grow would cut its title. */
    @Test
    @Config(fontScale = 2f)
    fun `at 2x font size nothing in the header is clipped, at rest or scrolled`() = assertHeaderFitsAtRestAndScrolled()

    /** On a short screen, such as landscape or one with the keyboard open, the header is one row (#644). */
    @Test
    fun `on a short screen the header is one row, at rest and scrolled, with Back and the action in view`() {
        val list = LazyListState()
        compose.setContent {
            YomuTheme {
                Box(Modifier.height(SHORT)) {
                    PaperScreen("Recent", list, onBack = {}, action = { Clear() }) {
                        LazyColumn(Modifier.fillMaxSize().testTag(BODY), state = list) { items(ROWS) { BodyRow(it) } }
                    }
                }
            }
        }
        assertEquals(ROW, bodyTop())
        assertHeaderInView("Recent", action = "Clear")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(ROWS - 1)
        compose.waitForIdle()
        assertEquals(ROW, bodyTop())
        assertHeaderInView("Recent", action = "Clear")
    }

    /** A header the scroll could shorten would let a body this close to fitting fit, scroll back and grow it again. */
    @Test
    fun `a body slightly taller than a short screen stays scrolled and the header keeps its height`() =
        assertSteadyAtTheEnd(SHORT)

    @Test
    fun `a body slightly taller than a tall screen stays scrolled and the header keeps its height`() =
        assertSteadyAtTheEnd(TALL)

    /** The keyboard shortens the screen frame by frame; the header shrinks once, straight down to one row. */
    @Test
    fun `when the keyboard shortens the screen the header shrinks to one row without bouncing`() {
        var screen by mutableStateOf(TALL)
        val scroll = ScrollState(0)
        compose.setContent { YomuTheme { Box(Modifier.height(screen)) { SlightlyTallScreen(scroll, SHORT) } } }
        val atRest = bodyTop()
        compose.mainClock.autoAdvance = false
        val tops = mutableListOf<Dp>()
        repeat(FRAMES) { frame ->
            screen = TALL - (TALL - SHORT) * minOf(1f, (frame + 1) / 15f)
            compose.mainClock.advanceTimeByFrame()
            tops += bodyTop()
        }
        assertTrue("header grew back: $tops", tops.zipWithNext().all { (a, b) -> b <= a })
        assertTrue("resting header $atRest", atRest > ROW)
        assertEquals(ROW, tops.last())
    }

    private fun assertSteadyAtTheEnd(screen: Dp) {
        val scroll = ScrollState(0)
        compose.setContent { YomuTheme { Box(Modifier.height(screen)) { SlightlyTallScreen(scroll, screen) } } }
        compose.runOnIdle { runBlocking { scroll.scrollTo(scroll.maxValue) } }
        compose.waitForIdle()
        val top = bodyTop()
        val offset = scroll.value
        assertTrue("the body should overflow a little, scrolled $offset", offset > 0)
        compose.mainClock.autoAdvance = false
        repeat(FRAMES) {
            compose.mainClock.advanceTimeByFrame()
            assertEquals(top, bodyTop())
            assertEquals(offset, scroll.value)
        }
    }

    /** A body [OVERFLOW] taller than the room left under a header at its resting height on a [screen]-tall screen. */
    @Composable
    private fun SlightlyTallScreen(scroll: ScrollState, screen: Dp) {
        val header = if (screen < SHORT_SCREEN) HEADER_ROW else HEADER_ROW + HEADER_TOP_AT_REST
        PaperScreen("Your server", scroll, onBack = {}) {
            Column(Modifier.fillMaxSize().testTag(BODY).verticalScroll(scroll)) {
                Spacer(Modifier.height(screen - header + OVERFLOW))
            }
        }
    }

    private fun bodyTop(): Dp = compose.onNodeWithTag(BODY).getBoundsInRoot().top

    private fun assertHeaderFitsAtRestAndScrolled() {
        val list = LazyListState()
        compose.setContent {
            YomuTheme {
                PaperScreen("Translator", list, onBack = {}, action = { Clear() }) {
                    LazyColumn(Modifier.fillMaxSize(), state = list) { items(ROWS) { BodyRow(it) } }
                }
            }
        }
        assertHeaderFits("Translator", action = "Clear")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(ROWS / 2)
        compose.waitForIdle()
        assertHeaderFits("Translator", action = "Clear")
    }

    private fun assertHeaderInView(title: String, action: String?) {
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        title(title).assertIsDisplayed()
        action?.let { compose.onNodeWithText(it).assertIsDisplayed() }
    }

    /** Every part of the header is drawn whole: the title's text has room, and nothing is pushed past the screen. */
    private fun assertHeaderFits(title: String, action: String) {
        assertHeaderInView(title, action)
        assertFalse("the title's text overflows", titleLayout(title).hasVisualOverflow)
        val screen = compose.onRoot().getBoundsInRoot()
        for (part in listOf(compose.onNodeWithContentDescription("Back"), title(title), compose.onNodeWithText(action))) {
            val bounds = part.getBoundsInRoot()
            assertTrue("$bounds is outside $screen", bounds.left >= screen.left && bounds.right <= screen.right && bounds.top >= screen.top)
        }
    }

    private fun titleLayout(text: String): TextLayoutResult {
        val layout = mutableListOf<TextLayoutResult>()
        title(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layout)
        return layout.single()
    }

    private fun titleHeight(): Dp = title("Settings").getBoundsInRoot().let { it.bottom - it.top }

    private fun title(text: String): SemanticsNodeInteraction =
        compose.onNode(hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))

    @Composable
    private fun ColumnScreen(title: String, scroll: ScrollState) {
        PaperScreen(title, scroll, onBack = {}) {
            Column(Modifier.fillMaxSize().testTag(BODY).verticalScroll(scroll)) { repeat(ROWS) { BodyRow(it) } }
        }
    }

    @Composable
    private fun BodyRow(index: Int) = Text("Row $index", Modifier.height(48.dp))

    @Composable
    private fun Clear() = TextButton(onClick = {}) { Text("Clear") }

    private companion object {
        const val ROWS = 60
        const val BODY = "body"
        const val LONG_TITLE = "Title wide enough to wrap once"
        const val FRAMES = 30
        val ROW = HEADER_ROW
        val OVERFLOW = 8.dp
        val SHORT = 200.dp
        val TALL = 600.dp
    }
}
