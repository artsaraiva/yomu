package com.yomu.app.service

import com.yomu.app.translation.AppDestination
import com.yomu.app.translation.PageActionOutcome
import com.yomu.app.translation.ReaderAction
import com.yomu.app.translation.Translator
import com.yomu.core.TargetLanguage
import com.yomu.core.TranslatableBubble
import com.yomu.core.TranslatablePage
import com.yomu.core.TranslationSlot
import com.yomu.pipeline.PipelineResult
import com.yomu.pipeline.translation.TranslatedBubble
import com.yomu.pipeline.translation.TranslationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.Mockito

/** A translator's action on the page on screen, from the reading panel (#670). */
class PageActionTest {

    @Test
    fun `a translator offers no page action unless it brings one`() {
        val plain = Translator("plain", "Plain", { true }, lazyOf(Mockito.mock(TranslationSlot::class.java)))

        assertNull(plain.pageAction())
    }

    @Test
    fun `the page handed over is the last page's read text in reading order, in its target language, without blank bubbles`() {
        val bubbles = listOf(
            TranslatedBubble(4, "ルフィ！", "Luffy!", answered = true, sourceText = "Luffy！"),
            TranslatedBubble(2, "  ", "", answered = false),
            TranslatedBubble(7, "どこだ", "どこだ", answered = false)
        )
        val result = PipelineResult(
            emptyList(), TranslationResult(bubbles, "", 0L, targetLanguage = TargetLanguage.SPANISH), 100, 100, 0L
        )

        val page = onScreenPage(result)

        assertEquals(
            TranslatablePage(listOf(listOf(TranslatableBubble(4, "ルフィ！"), TranslatableBubble(7, "どこだ"))), TargetLanguage.SPANISH),
            page
        )
    }

    @Test
    fun `a page with no text hands over no panels`() {
        val result = PipelineResult(emptyList(), TranslationResult(emptyList(), "", 0L), 100, 100, 0L)

        assertEquals(emptyList<List<TranslatableBubble>>(), onScreenPage(result).panels)
    }

    @Test
    fun `what an action says goes on the status line, with its tap action's label on the last line`() {
        assertEquals("Done", statusLine(PageActionOutcome.Say("Done")))
        assertEquals(
            "Signed out\nTap to sign in",
            statusLine(PageActionOutcome.Say("Signed out", ReaderAction("Tap to sign in", AppDestination("settings/third"))))
        )
    }
}
