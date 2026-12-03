package com.yomu.app.service

import android.graphics.Bitmap
import android.graphics.RectF
import com.yomu.app.overlay.OverlayBounds
import com.yomu.core.GenerationParams
import com.yomu.core.RuntimeLimits
import com.yomu.core.TargetLanguage
import com.yomu.core.TranslationOutcome
import com.yomu.pipeline.PipelineResult
import com.yomu.pipeline.TranslationPipeline.Stage
import com.yomu.pipeline.bubble.RegionFound
import com.yomu.pipeline.ocr.OcrResult
import com.yomu.pipeline.translation.TranslatedBubble
import com.yomu.pipeline.translation.TranslationResult
import com.yomu.pipeline.typesetting.TypesetBubble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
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

    private fun drawnBubble(id: Int, text: String) = TypesetBubble(id, text, "原文$id", 14f, listOf(text), floatArrayOf(id * 10f, 0f, id * 10f + 8f, 8f))

    /** A page of [ids], each answered, drawn and read, with timings and a reply of its own run. */
    private fun pageRun(ids: List<Int>, reply: String, totalMs: Long, outcome: TranslationOutcome = TranslationOutcome.SUCCESS) = PipelineResult(
        typesetBubbles = ids.map { drawnBubble(it, "Line $it") },
        translationResult = TranslationResult(ids.map { TranslatedBubble(it, "原文$it", "Line $it", answered = true) }, reply, totalMs / 2, outcome),
        pageWidth = width,
        pageHeight = height,
        totalTimeMs = totalMs,
        timeToFirstBubbleMs = totalMs / 3,
        stageTimesMs = mapOf(Stage.BUBBLE_DETECTION to totalMs / 10, Stage.TRANSLATION to totalMs / 2),
        bubbleBounds = ids.associateWith { floatArrayOf(it * 10f, 0f, it * 10f + 8f, 8f) },
        reads = ids.associateWith { OcrResult("原文$it", 0.95f, floatArrayOf()) },
        droppedReads = mapOf(ids.last() + 100 to "12:00"),
        typesetMs = totalMs / 20
    )

    @Test
    fun `a joined page holds the page's bubbles, then the region's, with every id, bound and read`() {
        val page = pageRun(listOf(1, 2), "[1] Line 1\n[2] Line 2", totalMs = 9_000L)
        val region = pageRun(listOf(3, 4), "[3] Line 3\n[4] Line 4", totalMs = 3_000L)

        val joined = joinRegion(page, region)

        assertEquals(listOf(1, 2, 3, 4), joined.typesetBubbles.map { it.bubbleId })
        assertEquals(page.translationResult.translations + region.translationResult.translations, joined.translationResult.translations)
        assertEquals(listOf(1, 2, 3, 4), joined.bubbleBounds.keys.toList())
        assertEquals(listOf(30f, 0f, 38f, 8f), joined.bubbleBounds.getValue(3).toList())
        assertEquals(listOf(1, 2, 3, 4), joined.reads.keys.toList())
        assertEquals(mapOf(102 to "12:00", 104 to "12:00"), joined.droppedReads)
    }

    /** The region's own timings and reply live in its box, so the page's describe the page's own run. */
    @Test
    fun `a joined page keeps the page's size, timings, reply and outcome`() {
        val page = pageRun(listOf(1, 2), "page reply", totalMs = 9_000L)
        val region = pageRun(listOf(3), "region reply", totalMs = 3_000L, outcome = TranslationOutcome.TIMEOUT)

        val joined = joinRegion(page, region)

        assertEquals(listOf(width, height), listOf(joined.pageWidth, joined.pageHeight))
        assertEquals(listOf(9_000L, 3_000L, 450L), listOf(joined.totalTimeMs, joined.timeToFirstBubbleMs, joined.typesetMs))
        assertEquals(page.stageTimesMs, joined.stageTimesMs)
        assertEquals("page reply", joined.translationResult.rawResponse)
        assertEquals(4_500L, joined.translationResult.translationTimeMs)
        assertEquals(TranslationOutcome.SUCCESS, joined.translationResult.outcome)
    }

    @Test
    fun `a joined last page keeps its capture, fingerprint and settings and adds each box in the order drawn`() {
        val last = lastPage(fingerprint(screen(1))).let { PageRecord(it.capture, it.fingerprint, pageRun(listOf(1, 2), "page", 9_000L), settings, recalled = true) }
        val first = PageBox(floatArrayOf(0f, 0f, 40f, 40f), RegionFound.DETECTED, pageRun(listOf(3), "first", 2_000L))
        val second = PageBox(floatArrayOf(50f, 0f, 90f, 40f), RegionFound.FALLBACK, pageRun(listOf(4), "second", 1_000L))

        val joined = last.joined(first).joined(second)

        assertSame(last.capture, joined.capture)
        assertSame(last.fingerprint, joined.fingerprint)
        assertEquals(settings, joined.settings)
        assertTrue(joined.recalled)
        assertEquals(listOf(first, second), joined.boxes)
        assertEquals(listOf(1, 2, 3, 4), joined.page.typesetBubbles.map { it.bubbleId })
    }

    /** Detection numbers from 1 and leaves gaps where it drops a bubble, so the highest id is the one to follow. */
    @Test
    fun `a region joining a page numbers on from the page's highest bubble id`() {
        assertEquals(8, pageRun(listOf(2, 7, 5), "page", 9_000L).nextBubbleId())
    }
}
