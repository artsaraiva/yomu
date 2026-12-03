package com.yomu.app.service

import android.graphics.Bitmap
import android.graphics.RectF
import com.yomu.app.overlay.OverlayBounds
import com.yomu.core.GenerationParams
import com.yomu.core.RuntimeLimits
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.PipelineResult
import com.yomu.pipeline.ocr.OcrResult
import com.yomu.pipeline.translation.TranslatedBubble
import com.yomu.pipeline.translation.TranslationResult
import com.yomu.pipeline.typesetting.TypesetBubble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RegionJoinTest {

    private val width = 256
    private val height = 256
    private val statusBar = OverlayBounds(0f, 0f, width.toFloat(), 24f)
    private val settings = PageSettings(
        translationModel = "qwen2.5-1.5b",
        detectionModel = "bubble-detector",
        ocrModel = "manga-ocr",
        generation = GenerationParams(),
        runtime = RuntimeLimits(threads = 4, contextTokens = 2048),
        detectionThreshold = 0.25f,
        fontScale = 1.0f,
        targetLanguage = TargetLanguage.ENGLISH,
        glossary = emptyList()
    )

    /** Textured art with a bright square whose place depends on [number], so two numbers are two screens. */
    private fun screen(number: Int, frameWidth: Int = width, change: (x: Int, y: Int, level: Int) -> Int = { _, _, level -> level }) =
        IntArray(frameWidth * height) { index ->
            val x = index % frameWidth
            val y = index / frameWidth
            val level = change(x, y, if (x / 32 == number && y / 32 == 2) 255 else (x * 7 + y * 13) % 200)
            (0xFF shl 24) or (level shl 16) or (level shl 8) or level
        }

    private fun fingerprint(pixels: IntArray, frameWidth: Int = width) =
        PageFingerprint.of(pixels, frameWidth, height, listOf(statusBar))

    private val translated = PipelineResult(
        typesetBubbles = emptyList(),
        translationResult = TranslationResult(emptyList(), "", 0L),
        pageWidth = width,
        pageHeight = height,
        totalTimeMs = 0L
    )

    private fun lastPage(fingerprint: PageFingerprint, pageSettings: PageSettings = settings) = PageRecord(
        capture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888),
        fingerprint = fingerprint,
        page = translated,
        settings = pageSettings,
        recalled = false
    )

    @Test
    fun `a box drawn on the last page's screen with its settings joins it`() {
        assertTrue(joinsLastPage(fingerprint(screen(1)), settings, lastPage(fingerprint(screen(1)))))
    }

    @Test
    fun `a box on another screen is drawn alone`() {
        assertFalse(joinsLastPage(fingerprint(screen(2)), settings, lastPage(fingerprint(screen(1)))))
    }

    @Test
    fun `a box on a frame of another size is drawn alone`() {
        assertFalse(joinsLastPage(fingerprint(screen(1, frameWidth = 320), frameWidth = 320), settings, lastPage(fingerprint(screen(1)))))
    }

    @Test
    fun `a box drawn after the target language changed is drawn alone`() {
        val spanish = settings.copy(targetLanguage = TargetLanguage.SPANISH)

        assertFalse(joinsLastPage(fingerprint(screen(1)), spanish, lastPage(fingerprint(screen(1)))))
    }

    @Test
    fun `a box drawn after any other setting changed is drawn alone`() {
        val bigger = settings.copy(fontScale = 1.2f)

        assertFalse(joinsLastPage(fingerprint(screen(1)), bigger, lastPage(fingerprint(screen(1)))))
    }

    @Test
    fun `a box with no last page is drawn alone`() {
        assertFalse(joinsLastPage(fingerprint(screen(1)), settings, lastPage = null))
    }

    @Test
    fun `a status bar that changed alone still joins`() {
        val clockTicked = screen(1) { _, y, level -> if (y < 24) 255 - level else level }

        assertTrue(joinsLastPage(fingerprint(clockTicked), settings, lastPage(fingerprint(screen(1)))))
    }

    /** Only a drawn translation hides its bubble, so a region reads again what the page left in Japanese. */
    @Test
    fun `the glyph boxes a page drew over are those of its typeset bubbles, not its skipped or unanswered ones`() {
        val drawn = floatArrayOf(10f, 10f, 60f, 90f)
        val page = translated.copy(
            typesetBubbles = listOf(TypesetBubble(1, "Hello", "こんにちは", 14f, listOf("Hello"), drawn)),
            translationResult = TranslationResult(
                listOf(TranslatedBubble(1, "こんにちは", "Hello", answered = true), TranslatedBubble(3, "えっ", "えっ", answered = false)),
                "",
                0L
            ),
            bubbleBounds = linkedMapOf(1 to drawn, 2 to floatArrayOf(100f, 10f, 150f, 90f), 3 to floatArrayOf(200f, 10f, 250f, 90f)),
            reads = mapOf(2 to OcrResult("よくラるって", 0.738f, floatArrayOf()))
        )

        assertEquals(listOf(RectF(10f, 10f, 60f, 90f)), page.drawnGlyphBoxes())
    }
}
