package com.yomu.app.service

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.translation.AppDestination
import com.yomu.app.translation.ReaderAction
import com.yomu.app.translation.ReaderMessage
import com.yomu.app.translation.Translator
import com.yomu.core.ERROR_MODEL_MISSING
import com.yomu.core.TranslationOutcome
import com.yomu.core.TranslationSlot
import com.yomu.ml.LlamaTranslationBridge
import com.yomu.pipeline.PipelineResult
import com.yomu.pipeline.translation.TranslatedBubble
import com.yomu.pipeline.translation.TranslationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.mockito.Mockito

/** What the overlay draws and puts on the status line once a page is done (#509). */
@RunWith(RobolectricTestRunner::class)
class PageEndTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val third = Translator(
        "third", "Third", { true }, lazyOf(Mockito.mock(TranslationSlot::class.java)),
        readerMessages = mapOf(
            "third_quota" to ReaderMessage("Third is out of quota for today"),
            "third_signed_out" to ReaderMessage("Third signed you out", ReaderAction("Tap to sign in", AppDestination("settings/third")))
        )
    )
    private val onDevice = Translator.onDevice(Mockito.mock(LlamaTranslationBridge::class.java))
    private var asked = 0
    private val noting = Translator(
        "noting", "Noting", { true }, lazyOf(Mockito.mock(TranslationSlot::class.java)),
        readerMessages = mapOf("noting_down" to ReaderMessage("Noting is down")),
        pageNote = { "Noting answered from its cache".also { asked++ } }
    )

    @Test
    fun `a page another translator failed shows that translator's message`() {
        val page = page(TranslationOutcome.ERROR, "third_quota", answered = false)

        val end = pageEnd(resources, page, third)

        assertNull(end.shown)
        assertEquals("Failed: Third is out of quota for today", end.statusLine)
    }

    @Test
    fun `a page another translator failed mid-reply is drawn with that translator's message`() {
        val page = page(TranslationOutcome.ERROR, "third_quota", answered = true)

        val end = pageEnd(resources, page, third)

        assertSame(page, end.shown)
        assertEquals("Third is out of quota for today", end.statusLine)
    }

    @Test
    fun `a message with an action leaves its label on the status line and the action to tap`() {
        val failed = pageEnd(resources, page(TranslationOutcome.ERROR, "third_signed_out", answered = false), third)
        val drawn = pageEnd(resources, page(TranslationOutcome.ERROR, "third_signed_out", answered = true), third)

        assertEquals("Failed: Third signed you out\nTap to sign in", failed.statusLine)
        assertEquals("Third signed you out\nTap to sign in", drawn.statusLine)
        assertEquals(ReaderAction("Tap to sign in", AppDestination("settings/third")), failed.action)
        assertEquals(failed.action, drawn.action)
    }

    /** Auto mode would fail on every page that follows, so a failed page switches it off and says so (#573). */
    @Test
    fun `a page failed in auto mode says auto mode is off, above the action to tap`() {
        val failed = pageEnd(resources, page(TranslationOutcome.ERROR, "third_quota", answered = false), third, autoModeOn = true)
        val withAction = pageEnd(resources, page(TranslationOutcome.ERROR, "third_signed_out", answered = true), third, autoModeOn = true)

        assertEquals("Failed: Third is out of quota for today\nAuto mode is off", failed.statusLine)
        assertEquals("Third signed you out\nAuto mode is off\nTap to sign in", withAction.statusLine)
    }

    @Test
    fun `a translated page in auto mode says nothing about auto mode`() {
        val end = pageEnd(resources, page(TranslationOutcome.SUCCESS, null, answered = true), onDevice, autoModeOn = true)

        assertNull(end.statusLine)
        assertFalse(end.switchesAutoModeOff)
    }

    /** With the server down every page would fail, and the notice would repeat on every page turned (#573). */
    @Test
    fun `a page failed in auto mode switches auto mode off`() {
        assertTrue(pageEnd(resources, page(TranslationOutcome.ERROR, "third_quota", answered = false), third, autoModeOn = true).switchesAutoModeOff)
        assertFalse(pageEnd(resources, page(TranslationOutcome.ERROR, "third_quota", answered = false), third).switchesAutoModeOff)
    }

    @Test
    fun `a page stopped before its result in auto mode says auto mode is off and switches it off`() {
        val stopped = stoppedPage(resources, "Couldn't load the reading kit. Try again.", autoModeOn = true, byAutoMode = true)

        assertEquals(StoppedPage("Failed: Couldn't load the reading kit. Try again.\nAuto mode is off", switchesAutoModeOff = true), stopped)
    }

    @Test
    fun `a page stopped before its result without auto mode only says why`() {
        val stopped = stoppedPage(resources, "Couldn't capture the screen. Try again.", autoModeOn = false, byAutoMode = false)

        assertEquals(StoppedPage("Failed: Couldn't capture the screen. Try again.", switchesAutoModeOff = false), stopped)
    }

    /** Auto mode reacts to any screen that settles, such as a chapter list, so finding no bubbles is no failure. */
    @Test
    fun `a page with no bubbles leaves auto mode on, and one auto mode started draws nothing`() {
        val started = stoppedPage(resources, "No speech bubbles found on this page", autoModeOn = true, byAutoMode = true)
        val tapped = stoppedPage(resources, "No speech bubbles found on this page", autoModeOn = true, byAutoMode = false)

        assertEquals(StoppedPage(statusLine = null, switchesAutoModeOff = false), started)
        assertEquals(StoppedPage("Failed: No speech bubbles found on this page", switchesAutoModeOff = false), tapped)
    }

    @Test
    fun `a message without an action, or a page with no failure, has nothing to tap`() {
        assertNull(pageEnd(resources, page(TranslationOutcome.ERROR, "third_quota", answered = false), third).action)
        assertNull(pageEnd(resources, page(TranslationOutcome.SUCCESS, null, answered = true), third).action)
    }

    @Test
    fun `a code the translator has no message for falls back to the phone's messages`() {
        val page = page(TranslationOutcome.NOT_LOADED, ERROR_MODEL_MISSING, answered = false)

        assertEquals("Failed: Translation model is missing — download it again in Settings", pageEnd(resources, page, onDevice).statusLine)
        assertEquals("Failed: Translation model is missing — download it again in Settings", pageEnd(resources, page, third).statusLine)
    }

    @Test
    fun `a translated page is drawn with its untranslated count`() {
        val page = page(TranslationOutcome.SUCCESS, null, answered = true, unanswered = 1)

        val end = pageEnd(resources, page, third)

        assertSame(page, end.shown)
        assertEquals("1 of 2 bubbles not translated", end.statusLine)
    }

    @Test
    fun `a translated page shows its translator's note`() {
        val page = page(TranslationOutcome.SUCCESS, null, answered = true)

        val end = pageEnd(resources, page, noting)

        assertSame(page, end.shown)
        assertEquals("Noting answered from its cache", end.statusLine)
        assertNull(end.failure)
        assertEquals(1, asked)
    }

    @Test
    fun `a note sits under the untranslated count`() {
        val end = pageEnd(resources, page(TranslationOutcome.SUCCESS, null, answered = true, unanswered = 1), noting)

        assertEquals("1 of 2 bubbles not translated\nNoting answered from its cache", end.statusLine)
    }

    @Test
    fun `a failed page shows only its failure, drawn or not, and asks for no note`() {
        val failed = pageEnd(resources, page(TranslationOutcome.ERROR, "noting_down", answered = false), noting)
        val drawn = pageEnd(resources, page(TranslationOutcome.ERROR, "noting_down", answered = true), noting)

        assertEquals("Failed: Noting is down", failed.statusLine)
        assertEquals("Noting is down", drawn.statusLine)
        assertEquals(0, asked)
    }

    @Test
    fun `a translator with no note leaves a translated page's status line empty`() {
        val page = page(TranslationOutcome.SUCCESS, null, answered = true)

        assertNull(pageEnd(resources, page, third).statusLine)
        assertNull(pageEnd(resources, page, onDevice).statusLine)
        assertNull(pageEnd(resources, page, null).statusLine)
    }

    /** Nothing in the box survived OCR's gates, so the model was never called; a tighter box may read (#575). */
    @Test
    fun `a region with no translations says nothing readable is in the box and leaves auto mode on`() {
        val empty = PipelineResult(emptyList(), TranslationResult(emptyList(), "", 0L), 100, 100, 0L)

        val region = pageEnd(resources, empty, onDevice, autoModeOn = true, region = true)

        assertEquals("Nothing readable in the box", region.statusLine)
        assertNull(region.failure)
        assertFalse(region.switchesAutoModeOff)
        assertNull(pageEnd(resources, empty, onDevice, autoModeOn = true).statusLine)
    }

    /** Nothing else on screen names the double-tap that opens a kept box (#608). */
    @Test
    fun `a box just drawn ends on the hint that the button's double-tap adjusts it, under whatever else the line says`() {
        val hint = boxEditHint(resources, touchExploration = false)
        assertEquals("Double-tap the button to move or resize the box", hint)
        val empty = PipelineResult(emptyList(), TranslationResult(emptyList(), "", 0L), 100, 100, 0L)
        val page = page(TranslationOutcome.SUCCESS, null, answered = true)

        assertEquals(hint, pageEnd(resources, page, onDevice, region = true, boxEditHint = hint).statusLine)
        assertEquals("Noting answered from its cache\n$hint", pageEnd(resources, page, noting, region = true, boxEditHint = hint).statusLine)
        assertEquals("Nothing readable in the box\n$hint", pageEnd(resources, empty, onDevice, region = true, boxEditHint = hint).statusLine)
    }

    /** Under TalkBack a double-tap is a click, which starts a page; the edit is the button's own action there (#608). */
    @Test
    fun `the hint names the button's action, not the double-tap, while touch exploration is on`() {
        assertEquals("To move or resize the box, use the button's Adjust the box action", boxEditHint(resources, touchExploration = true))
    }

    /** A failure names its cause and what to do; the hint waits for a box that read. */
    @Test
    fun `a box just drawn that its translator fails keeps the status line to the failure`() {
        val failed = page(TranslationOutcome.ERROR, "noting_down", answered = false)

        assertEquals("Failed: Noting is down", pageEnd(resources, failed, noting, region = true, boxEditHint = "Adjust it").statusLine)
    }

    /** Auto mode reads a kept box on every page the reader turns (#582); a page with no text there is no news. */
    @Test
    fun `a kept box auto mode read with nothing readable in it says nothing`() {
        val empty = PipelineResult(emptyList(), TranslationResult(emptyList(), "", 0L), 100, 100, 0L)

        val end = pageEnd(resources, empty, onDevice, autoModeOn = true, region = true, byAutoMode = true)

        assertNull(end.statusLine)
        assertNull(end.failure)
        assertFalse(end.switchesAutoModeOff)
    }

    @Test
    fun `a kept box auto mode read that its translator fails still switches auto mode off and says so`() {
        val failed = page(TranslationOutcome.ERROR, "third_quota", answered = false)

        val end = pageEnd(resources, failed, third, autoModeOn = true, region = true, byAutoMode = true)

        assertEquals("Failed: Third is out of quota for today\nAuto mode is off", end.statusLine)
        assertTrue(end.switchesAutoModeOff)
    }

    @Test
    fun `a region its translator fails ends as a tapped page does`() {
        val failed = page(TranslationOutcome.ERROR, "third_quota", answered = false)

        val region = pageEnd(resources, failed, third, autoModeOn = true, region = true)

        assertEquals(pageEnd(resources, failed, third, autoModeOn = true), region)
        assertTrue(region.switchesAutoModeOff)
    }

    @Test
    fun `a translated region is drawn with its untranslated count, as a page is`() {
        val translated = page(TranslationOutcome.SUCCESS, null, answered = true, unanswered = 1)

        assertEquals(pageEnd(resources, translated, noting), pageEnd(resources, translated, noting, region = true))
    }

    private fun page(outcome: TranslationOutcome, errorCode: String?, answered: Boolean, unanswered: Int = 0): PipelineResult {
        val bubbles = listOf(TranslatedBubble(1, "こんにちは", if (answered) "Hello" else "こんにちは", answered)) +
            (1..unanswered).map { TranslatedBubble(1 + it, "またね", "またね", false) }
        return PipelineResult(emptyList(), TranslationResult(bubbles, "", 0L, outcome, errorCode), 100, 100, 0L)
    }
}
