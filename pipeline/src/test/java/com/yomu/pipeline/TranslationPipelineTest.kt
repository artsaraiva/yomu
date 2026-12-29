package com.yomu.pipeline

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.yomu.core.GlossaryEntry
import com.yomu.core.PageTranslation
import com.yomu.core.ReadingDirection
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.bubble.Bubble
import com.yomu.pipeline.bubble.BubbleDetector
import com.yomu.pipeline.bubble.RegionFound
import com.yomu.pipeline.context.ContextAssembler
import com.yomu.pipeline.ocr.OcrEngine
import com.yomu.pipeline.ocr.OcrReader
import com.yomu.pipeline.ocr.OcrResult
import com.yomu.pipeline.translation.FakeTranslationSlot
import com.yomu.pipeline.translation.TranslationEngine
import com.yomu.pipeline.typesetting.TypesetBubble
import com.yomu.pipeline.typesetting.Typesetter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TranslationPipelineTest {

    private val statusBar = RectF(0f, 0f, 400f, 40f)
    private val clock = Bubble(1, RectF(10f, 5f, 60f, 35f), 0.9f)
    private val speech = Bubble(2, RectF(100f, 100f, 180f, 300f), 0.9f)
    private val sfx = Bubble(3, RectF(220f, 100f, 280f, 300f), 0.9f)
    private val caption = Bubble(4, RectF(300f, 100f, 370f, 300f), 0.9f)
    private val terse = Bubble(5, RectF(10f, 320f, 100f, 390f), 0.9f)
    // Photos' share icon and label, read with the icon as a kana (#442), and a dialogue line with an acronym.
    private val toolbarLabel = Bubble(6, RectF(200f, 320f, 240f, 390f), 0.9f)
    private val acronymLine = Bubble(7, RectF(250f, 320f, 280f, 390f), 0.9f)

    // The fake OCR sees only a crop, so each box above has its own width to be told apart by.
    private val readsByCropWidth = mapOf(
        50 to "12:00", 80 to "こんにちは", 60 to "!?", 70 to "よくラるって", 90 to "御意", 40 to "ぺ。Share", 30 to "GPSのっけて",
        55 to "안녕하세요", 65 to "반가워요", 45 to "ドーン", 35 to "Share",
        52 to "你好", 62 to "再见"
    )
    // Emulator scores from #366: a garbled caption, and a clean two-kanji line.
    private val confidenceByCropWidth = mapOf(70 to 0.738f, 90 to 0.898f)
    private val reads = mutableListOf<String>()
    private val cropWidths = mutableListOf<Int>()
    private val detectedSizes = mutableListOf<Pair<Int, Int>>()
    private val slot = FakeTranslationSlot(PageTranslation(mapOf(2 to "Hello", 3 to "What?"), "", 1L))

    private fun pipeline(vararg boxes: Bubble) = TranslationPipeline(
        detector(boxes.toList()),
        ocr(),
        ContextAssembler(),
        TranslationEngine { slot },
        Typesetter()
    )

    private fun detector(boxes: List<Bubble>): BubbleDetector = Mockito.mock(BubbleDetector::class.java) { invocation ->
        when (invocation.method.name) {
            "isModelLoaded" -> true
            "detect" -> boxes.also { detectedSizes += invocation.getArgument<Bitmap>(0).let { it.width to it.height } }
            else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
        }
    }

    private fun ocr(): OcrEngine = Mockito.mock(OcrEngine::class.java) { invocation ->
        when (invocation.method.name) {
            "isModelLoaded" -> true
            "extractText" -> {
                val width = invocation.getArgument<Bitmap>(0).width
                val text = readsByCropWidth.getValue(width)
                reads += text
                cropWidths += width
                OcrResult(text, confidenceByCropWidth[width] ?: 1f, floatArrayOf())
            }
            else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
        }
    }

    private fun page(): Bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.WHITE)
    }

    @Test
    fun `a box centered in an ignored region never reaches OCR`() = runTest {
        pipeline(clock, speech).processPage(page(), ignoredRegions = listOf(statusBar), targetLanguage = TargetLanguage.ENGLISH)

        assertEquals(listOf("こんにちは"), reads)
    }

    @Test
    fun `a read with no kana or kanji never reaches onOcrComplete, the slot or onBubble`() = runTest {
        val previewed = mutableListOf<Int>()
        val drawn = mutableListOf<Int>()

        pipeline(speech, sfx).processPage(
            page(),
            onOcrComplete = { bubbleId, _, _ -> previewed += bubbleId },
            onBubble = { drawn += it.bubbleId },
            targetLanguage = TargetLanguage.ENGLISH
        )

        assertEquals(listOf(2), previewed)
        assertEquals(listOf(listOf(2 to "こんにちは")), slot.pagePairs())
        assertEquals(listOf(2), drawn)
    }

    @Test
    fun `a read with more Latin letters than kana and kanji never reaches the slot`() = runTest {
        pipeline(speech, toolbarLabel, acronymLine).processPage(page(), targetLanguage = TargetLanguage.ENGLISH)

        assertEquals(setOf(2 to "こんにちは", 7 to "GPSのっけて"), slot.pagePairs().flatten().toSet())
    }

    @Test
    fun `an unsure read never reaches onOcrComplete, the slot or onBubble, but stays in the result`() = runTest {
        val previewed = mutableListOf<Int>()
        val drawn = mutableListOf<Int>()

        val result = pipeline(speech, caption).processPage(
            page(),
            onOcrComplete = { bubbleId, _, _ -> previewed += bubbleId },
            onBubble = { drawn += it.bubbleId },
            targetLanguage = TargetLanguage.ENGLISH
        )

        assertEquals(listOf(2), previewed)
        assertEquals(listOf(listOf(2 to "こんにちは")), slot.pagePairs())
        assertEquals(listOf(2), drawn)
        assertEquals(
            mapOf(2 to ("こんにちは" to 1f), 4 to ("よくラるって" to 0.738f)),
            checkNotNull(result).reads.mapValues { (_, read) -> read.text to read.confidence }
        )
    }

    @Test
    fun `a bubble of eight columns reaches OCR whole, since Hayai keeps its shape`() = runTest {
        // Eight 4 px columns of ink, 6 px apart, across the speech bubble's 80 px crop.
        val page = page().apply {
            for (column in 0 until 8) for (x in 103 + column * 10 until 107 + column * 10) for (y in 110 until 290) setPixel(x, y, Color.BLACK)
        }

        pipeline(speech).processPage(page, targetLanguage = TargetLanguage.ENGLISH)

        assertEquals(listOf(80), cropWidths)
    }

    @Test
    fun `a clean read the decoder is less sure of is still translated`() = runTest {
        pipeline(terse).processPage(page(), targetLanguage = TargetLanguage.ENGLISH)

        assertEquals(listOf(listOf(5 to "御意")), slot.pagePairs())
    }

    @Test
    fun `the page is translated into the language it was asked for`() = runTest {
        val result = pipeline(speech).processPage(page(), targetLanguage = TargetLanguage.FRENCH)

        assertEquals(TargetLanguage.FRENCH, slot.pages.single().targetLanguage)
        assertEquals(TargetLanguage.FRENCH, result?.translationResult?.targetLanguage)
    }

    @Test
    fun `the page reaches the slot with the glossary applied`() = runTest {
        pipeline(speech).processPage(page(), targetLanguage = TargetLanguage.ENGLISH, glossary = listOf(GlossaryEntry("こんにちは", "Hello")))

        assertEquals(listOf(listOf(2 to "Hello")), slot.pagePairs())
    }

    @Test
    fun `the last finished page's whole time is kept for the readout`() = runTest {
        val pipeline = pipeline(speech)
        assertNull(pipeline.lastPageTotalMs)

        val result = pipeline.processPage(page(), targetLanguage = TargetLanguage.ENGLISH)

        assertEquals(result?.totalTimeMs, pipeline.lastPageTotalMs)
    }

    @Test
    fun `a page that fails keeps the time of the last one that finished`() = runTest {
        val pipeline = pipeline(speech)
        val finished = pipeline.processPage(page(), targetLanguage = TargetLanguage.ENGLISH)

        pipeline.processPage(page(), ignoredRegions = listOf(RectF(0f, 0f, 400f, 400f)), targetLanguage = TargetLanguage.ENGLISH)

        assertEquals(finished?.totalTimeMs, pipeline.lastPageTotalMs)
    }

    @Test
    fun `a page with no bubbles left reports its error without calling the slot`() = runTest {
        val errors = mutableListOf<Pair<TranslationPipeline.Stage, String>>()
        val callback = object : TranslationPipeline.PipelineCallback {
            override fun onStageProgress(stage: TranslationPipeline.Stage, progress: Float) = Unit
            override fun onError(stage: TranslationPipeline.Stage, message: String) {
                errors += stage to message
            }
            override fun onComplete(result: PipelineResult) = Unit
        }

        val result = pipeline(clock).processPage(page(), callback, ignoredRegions = listOf(statusBar), targetLanguage = TargetLanguage.ENGLISH)

        assertNull(result)
        assertEquals(listOf(TranslationPipeline.Stage.BUBBLE_DETECTION to "No speech bubbles found on this page"), errors)
        assertTrue(slot.pages.isEmpty())
    }

    @Test
    fun `a region's detector sees only the crop, and its bubbles come back in frame coordinates`() = runTest {
        // The speech bubble as the detector finds it in a crop that starts at (100, 100).
        val speechInCrop = Bubble(2, RectF(0f, 0f, 80f, 200f), 0.9f)

        val result = pipeline(speechInCrop).processRegion(page(), RectF(100f, 100f, 300f, 350f), targetLanguage = TargetLanguage.ENGLISH)

        assertEquals(listOf(200 to 250), detectedSizes)
        assertEquals(RegionFound.DETECTED, result?.found)
        assertEquals(listOf(100f, 100f, 180f, 300f), result?.page?.bubbleBounds?.getValue(2)?.toList())
        assertEquals(listOf(listOf(2 to "こんにちは")), slot.pagePairs())
    }

    @Test
    fun `a region with nothing detected in it is read as one bubble through OCR`() = runTest {
        val box = RectF(10f, 320f, 100f, 390f)

        val result = pipeline().processRegion(page(), box, targetLanguage = TargetLanguage.ENGLISH)

        assertEquals(RegionFound.FALLBACK, result?.found)
        assertEquals(listOf(90), cropWidths)
        assertEquals(listOf(listOf(1 to "御意")), slot.pagePairs())
        assertEquals(listOf(10f, 320f, 100f, 390f), result?.page?.bubbleBounds?.getValue(1)?.toList())
    }

    /** Drawing a box does not let a garbled read through (#366): the page comes back with nothing to translate. */
    @Test
    fun `an unsure read of a region's box gives a page with no translations and no model call`() = runTest {
        val result = pipeline().processRegion(page(), RectF(300f, 100f, 370f, 300f), targetLanguage = TargetLanguage.ENGLISH)

        assertEquals(RegionFound.FALLBACK, result?.found)
        assertEquals(listOf("よくラるって"), reads)
        assertTrue(checkNotNull(result).page.translationResult.translations.isEmpty())
        assertTrue(slot.pages.isEmpty())
    }

    @Test
    fun `a region's box read with no Japanese in it is never translated`() = runTest {
        val result = pipeline().processRegion(page(), RectF(10f, 5f, 60f, 35f), targetLanguage = TargetLanguage.ENGLISH)

        assertEquals(mapOf(1 to "12:00"), result?.page?.droppedReads)
        assertTrue(slot.pages.isEmpty())
    }

    /** A region joining a page (#579) reads only what the page has not drawn a translation over. */
    @Test
    fun `a region joining a page drops a bubble centred in a drawn glyph box and keeps one elsewhere`() = runTest {
        // The crop starts at (0, 100): the speech bubble, already drawn, and the terse line below it.
        val speechInCrop = Bubble(1, RectF(100f, 0f, 180f, 200f), 0.9f)
        val terseInCrop = Bubble(2, RectF(10f, 220f, 100f, 290f), 0.9f)

        val result = pipeline(speechInCrop, terseInCrop).processRegion(
            page(),
            RectF(0f, 100f, 400f, 400f),
            targetLanguage = TargetLanguage.ENGLISH,
            drawnGlyphBoxes = listOf(RectF(100f, 100f, 180f, 300f))
        )

        assertEquals(listOf("御意"), reads)
        assertEquals(RegionFound.DETECTED, result?.found)
        assertEquals(listOf(listOf(10f, 320f, 100f, 390f)), result?.page?.bubbleBounds?.values?.map { it.toList() })
    }

    @Test
    fun `a region whose every bubble is already drawn is read as one bubble`() = runTest {
        val terseInCrop = Bubble(1, RectF(0f, 0f, 90f, 70f), 0.9f)
        val box = RectF(10f, 320f, 100f, 390f)

        val result = pipeline(terseInCrop).processRegion(page(), box, targetLanguage = TargetLanguage.ENGLISH, drawnGlyphBoxes = listOf(box))

        assertEquals(RegionFound.FALLBACK, result?.found)
        assertEquals(listOf("御意"), reads)
    }

    /** A joined page's ids stay unique, so its bubble cards, streamed bubbles and report never mix two bubbles up. */
    @Test
    fun `a region's bubbles are numbered from the first id it is given`() = runTest {
        val speechInCrop = Bubble(1, RectF(100f, 0f, 180f, 200f), 0.9f)
        val terseInCrop = Bubble(2, RectF(10f, 220f, 100f, 290f), 0.9f)

        val result = pipeline(speechInCrop, terseInCrop).processRegion(
            page(), RectF(0f, 100f, 400f, 400f), targetLanguage = TargetLanguage.ENGLISH, firstId = 8
        )

        assertEquals(listOf(8, 9), result?.page?.bubbleBounds?.keys?.toList())
        assertEquals(listOf(8 to "こんにちは", 9 to "御意"), slot.pagePairs().flatten())
    }

    @Test
    fun `a region read as one bubble takes the first id it is given`() = runTest {
        val result = pipeline().processRegion(page(), RectF(10f, 320f, 100f, 390f), targetLanguage = TargetLanguage.ENGLISH, firstId = 8)

        assertEquals(listOf(8), result?.page?.bubbleBounds?.keys?.toList())
    }

    /** A white page with a balloon outline centred at (150, 200), radii 80 by 120, so a bubble in it can grow. */
    private fun pageWithBalloon(): Bitmap = page().apply {
        for (y in 0 until height) for (x in 0 until width) {
            val nx = (x - 150) / 80.0
            val ny = (y - 200) / 120.0
            if (nx * nx + ny * ny in 0.95..1.05) setPixel(x, y, Color.BLACK)
        }
    }

    @Test
    fun `a region joining a page keeps its fill clear of a translation the page drew`() = runTest {
        val speechInCrop = Bubble(2, RectF(110f, 150f, 190f, 250f), 0.9f)
        val drawn = RectF(195f, 120f, 205f, 140f)

        val result = pipeline(speechInCrop).processRegion(
            pageWithBalloon(), RectF(0f, 0f, 400f, 400f), targetLanguage = TargetLanguage.ENGLISH, drawnGlyphBoxes = listOf(drawn)
        )

        assertEquals(listOf(110f, 150f, 190f, 250f), result?.page?.typesetBubbles?.single()?.boundingBox?.toList())
    }

    @Test
    fun `a joined region leaves a gutter beside text that grew past its original glyphs`() = runTest {
        val speechInCrop = Bubble(1, RectF(110f, 150f, 190f, 250f), 0.9f)
        val oldGlyphs = RectF(230f, 150f, 310f, 250f)
        val painted = TypesetBubble(1, "Hello", "こんにちは", 14f, listOf("Hello"), floatArrayOf(200f, 140f, 330f, 260f))
        val result = pipeline(speechInCrop).processRegion(
            pageWithBalloon(), RectF(0f, 0f, 400f, 400f), targetLanguage = TargetLanguage.ENGLISH,
            drawnGlyphBoxes = listOf(oldGlyphs), drawnBubbles = listOf(painted), firstId = 2
        )

        val joined = requireNotNull(result).page.typesetBubbles.single()
        assertTrue(joined.boundingBox[2] + 6f <= painted.boundingBox[0])
    }

    @Test
    fun `a Korean page keeps Hangul, drops Latin and katakana, reads left to right and records Korean`() = runTest {
        val leftKorean = Bubble(10, RectF(20f, 100f, 75f, 200f), 0.9f)
        val rightKorean = Bubble(11, RectF(200f, 100f, 265f, 200f), 0.9f)
        val katakanaNoise = Bubble(12, RectF(10f, 300f, 55f, 350f), 0.9f)
        val latinLabel = Bubble(13, RectF(200f, 300f, 235f, 350f), 0.9f)

        val result = pipeline(rightKorean, leftKorean, katakanaNoise, latinLabel).processPage(
            page(),
            targetLanguage = TargetLanguage.ENGLISH,
            sourceLanguage = SourceLanguage.KOREAN
        )

        assertEquals(listOf(listOf(10 to "안녕하세요"), listOf(11 to "반가워요")), slot.pagePairs())
        assertEquals(SourceLanguage.KOREAN, slot.pages.single().sourceLanguage)
        assertEquals(SourceLanguage.KOREAN, result?.translationResult?.sourceLanguage)
        assertEquals(mapOf(12 to "ドーン", 13 to "Share"), result?.droppedReads)
    }

    @Test
    fun `a Korean region threads source language through OCR, slot and result`() = runTest {
        val result = pipeline().processRegion(
            page(),
            RectF(20f, 100f, 75f, 200f),
            targetLanguage = TargetLanguage.ENGLISH,
            sourceLanguage = SourceLanguage.KOREAN
        )

        assertEquals(listOf(listOf(1 to "안녕하세요")), slot.pagePairs())
        assertEquals(SourceLanguage.KOREAN, slot.pages.single().sourceLanguage)
        assertEquals(SourceLanguage.KOREAN, result?.page?.translationResult?.sourceLanguage)
    }

    @Test
    fun `a Chinese page defaults to left-to-right reading order`() = runTest {
        val leftChinese = Bubble(20, RectF(20f, 100f, 72f, 200f), 0.9f)
        val rightChinese = Bubble(21, RectF(200f, 100f, 262f, 200f), 0.9f)

        pipeline(rightChinese, leftChinese).processPage(
            page(),
            targetLanguage = TargetLanguage.ENGLISH,
            sourceLanguage = SourceLanguage.CHINESE
        )

        assertEquals(listOf(listOf(20 to "你好"), listOf(21 to "再见")), slot.pagePairs())
    }

    @Test
    fun `a Chinese page obeys an explicit right-to-left reading direction override`() = runTest {
        val leftChinese = Bubble(20, RectF(20f, 100f, 72f, 200f), 0.9f)
        val rightChinese = Bubble(21, RectF(200f, 100f, 262f, 200f), 0.9f)

        pipeline(rightChinese, leftChinese).processPage(
            page(),
            targetLanguage = TargetLanguage.ENGLISH,
            sourceLanguage = SourceLanguage.CHINESE,
            readingDirection = ReadingDirection.RIGHT_TO_LEFT
        )

        assertEquals(listOf(listOf(21 to "再见"), listOf(20 to "你好")), slot.pagePairs())
    }

    @Test
    fun `a Chinese region forwards an explicit right-to-left reading direction override`() = runTest {
        val leftInCrop = Bubble(1, RectF(20f, 0f, 72f, 100f), 0.9f)
        val rightInCrop = Bubble(2, RectF(200f, 0f, 262f, 100f), 0.9f)

        pipeline(leftInCrop, rightInCrop).processRegion(
            page(),
            RectF(0f, 100f, 400f, 220f),
            targetLanguage = TargetLanguage.ENGLISH,
            sourceLanguage = SourceLanguage.CHINESE,
            readingDirection = ReadingDirection.RIGHT_TO_LEFT
        )

        assertEquals(listOf(listOf(2 to "再见"), listOf(1 to "你好")), slot.pagePairs())
    }

    @Test
    fun `loadModels passes the OCR model spec to OcrEngine`() = runTest {
        var loadedBubblePath: String? = null
        var loadedSpec: OcrModelSpec? = null
        val mockDetector = Mockito.mock(BubbleDetector::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> {
                    loadedBubblePath = invocation.getArgument(0)
                    true
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        val mockOcr = Mockito.mock(OcrEngine::class.java) { invocation ->
            when (invocation.method.name) {
                "load" -> {
                    loadedSpec = invocation.getArgument(0)
                    true
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        val pipeline = TranslationPipeline(mockDetector, mockOcr, ContextAssembler(), TranslationEngine { slot }, Typesetter())
        val legacyPaths = ModelPaths("det.onnx", "pre.onnx", "dec.onnx", "tok.json", "pos.npy")
        val explicitPaths = ModelPaths("det.onnx", OcrModelSpec.Hayai("pre.onnx", "dec.onnx", "tok.json", "pos.npy"))

        assertEquals(explicitPaths, legacyPaths)
        assertTrue(pipeline.loadModels(legacyPaths))
        assertEquals("det.onnx", loadedBubblePath)
        assertEquals(OcrModelSpec.Hayai("pre.onnx", "dec.onnx", "tok.json", "pos.npy"), loadedSpec)
    }

    private fun trackingReader(label: String, events: MutableList<String>, text: String = "你好"): OcrReader = object : OcrReader {
        private var loaded = true
        override fun extractText(region: Bitmap): OcrResult? = if (loaded) OcrResult(text, 0.99f, floatArrayOf()) else null
        override fun isLoaded(): Boolean = loaded
        override fun release() {
            loaded = false
            events += "release:$label"
        }
    }

    @Test
    fun `ensureOcr skips reload when the same spec is already loaded and swaps cleanly between Hayai and PpOcrV6`() = runTest {
        val events = mutableListOf<String>()
        val hayai = OcrModelSpec.Hayai("pre.onnx", "dec.onnx", "tok.json", "pos.npy")
        val ppOcr = OcrModelSpec.PpOcrV6("det.onnx", "rec.onnx", "dict.txt")
        val engine = OcrEngine { spec ->
            val label = when (spec) {
                is OcrModelSpec.Hayai -> "hayai"
                is OcrModelSpec.PpOcrV6 -> "ppocr"
            }
            events += "open:$label"
            trackingReader(label, events)
        }
        val pipeline = TranslationPipeline(detector(emptyList()), engine, ContextAssembler(), TranslationEngine { slot }, Typesetter())
        pipeline.modelPaths = ModelPaths("bubble.onnx", hayai)

        assertTrue(pipeline.ensureOcr(hayai))
        assertTrue(pipeline.ensureOcr(hayai))
        assertTrue(pipeline.ensureOcr(ppOcr))
        assertTrue(pipeline.ensureOcr(ppOcr))
        assertTrue(pipeline.ensureOcr(hayai))

        assertEquals(
            listOf("open:hayai", "release:hayai", "open:ppocr", "release:ppocr", "open:hayai"),
            events
        )
        assertEquals(hayai, pipeline.modelPaths?.ocr)
    }

    @Test
    fun `ensureOcr reloads after unloadOcr clears the active reader`() = runTest {
        val events = mutableListOf<String>()
        val ppOcr = OcrModelSpec.PpOcrV6("det.onnx", "rec.onnx", "dict.txt")
        val engine = OcrEngine {
            events += "open:ppocr"
            trackingReader("ppocr", events)
        }
        val pipeline = TranslationPipeline(detector(emptyList()), engine, ContextAssembler(), TranslationEngine { slot }, Typesetter())

        assertTrue(pipeline.ensureOcr(ppOcr))
        pipeline.unloadOcr()
        assertFalse(engine.isModelLoaded())
        assertTrue(pipeline.ensureOcr(ppOcr))

        assertEquals(listOf("open:ppocr", "release:ppocr", "open:ppocr"), events)
    }

    @Test
    fun `ensureOcr waits for an in-flight page run before releasing the active reader`() = runTest {
        val events = mutableListOf<String>()
        val inDetect = CompletableDeferred<Unit>()
        val allowFinish = CompletableDeferred<Unit>()
        val hayai = OcrModelSpec.Hayai("pre.onnx", "dec.onnx", "tok.json", "pos.npy")
        val ppOcr = OcrModelSpec.PpOcrV6("det.onnx", "rec.onnx", "dict.txt")
        val blockingDetector = Mockito.mock(BubbleDetector::class.java) { invocation ->
            when (invocation.method.name) {
                "isModelLoaded" -> true
                "detect" -> {
                    inDetect.complete(Unit)
                    while (!allowFinish.isCompleted) Thread.sleep(5)
                    emptyList<Bubble>()
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        val engine = OcrEngine { spec ->
            val label = if (spec is OcrModelSpec.Hayai) "hayai" else "ppocr"
            events += "open:$label"
            trackingReader(label, events)
        }
        val pipeline = TranslationPipeline(blockingDetector, engine, ContextAssembler(), TranslationEngine { slot }, Typesetter())
        assertTrue(pipeline.ensureOcr(hayai))

        val pageJob = async(Dispatchers.IO) {
            pipeline.processPage(page(), targetLanguage = TargetLanguage.ENGLISH)
        }
        inDetect.await()
        val swapJob = launch(Dispatchers.IO) {
            assertTrue(pipeline.ensureOcr(ppOcr))
        }
        withContext(Dispatchers.IO) { Thread.sleep(30) }
        assertEquals(listOf("open:hayai"), events)

        allowFinish.complete(Unit)
        pageJob.await()
        swapJob.join()

        assertEquals(listOf("open:hayai", "release:hayai", "open:ppocr"), events)
    }

    @Test
    fun `loadModels keeps an OCR spec already loaded by ensureOcr without reloading it`() = runTest {
        val events = mutableListOf<String>()
        val ppOcr = OcrModelSpec.PpOcrV6("det.onnx", "rec.onnx", "dict.txt")
        var detectorLoaded = false
        val mockDetector = Mockito.mock(BubbleDetector::class.java) { invocation ->
            when (invocation.method.name) {
                "isModelLoaded" -> detectorLoaded
                "loadModel" -> {
                    events += "load:detector"
                    detectorLoaded = true
                    true
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        val engine = OcrEngine {
            events += "open:ppocr"
            trackingReader("ppocr", events)
        }
        val pipeline = TranslationPipeline(mockDetector, engine, ContextAssembler(), TranslationEngine { slot }, Typesetter())
        pipeline.modelPaths = ModelPaths("bubble.onnx", OcrModelSpec.Hayai("pre.onnx", "dec.onnx", "tok.json", "pos.npy"))

        assertTrue(pipeline.ensureOcr(ppOcr))
        assertTrue(pipeline.loadModels(checkNotNull(pipeline.modelPaths)))

        assertEquals(listOf("open:ppocr", "load:detector"), events)
    }
}
