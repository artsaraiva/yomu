package com.yomu.app.service

import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yomu.app.translation.Translator
import com.yomu.core.GenerationParams
import com.yomu.core.ReadingDirection
import com.yomu.core.RuntimeLimits
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.core.TranslationOutcome
import com.yomu.pipeline.PipelineResult
import com.yomu.pipeline.TranslationPipeline.Stage
import com.yomu.pipeline.bubble.BalloonShape
import com.yomu.pipeline.bubble.RegionFound
import com.yomu.pipeline.ocr.OcrResult
import com.yomu.pipeline.translation.TranslatedBubble
import com.yomu.pipeline.translation.TranslationResult
import com.yomu.pipeline.typesetting.TypesetBubble
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageReportTest {

    private val capture = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
    private val origin = ReportOrigin(appVersion = "1.0", device = "samsung SM-S911B")
    private val settings = PageSettings(
        translationModel = "qwen2.5-1.5b",
        detectionModel = "bubble-detector",
        ocrModel = "manga-ocr",
        generation = GenerationParams(temperature = 0.3f),
        runtime = RuntimeLimits(threads = 4, contextTokens = 2048),
        detectionThreshold = 0.25f,
        fontScale = 1.2f,
        targetLanguage = TargetLanguage.SPANISH,
        glossary = emptyList()
    )

    private fun page(
        bubbles: List<TranslatedBubble>,
        bounds: Map<Int, FloatArray>,
        rawResponse: String,
        outcome: TranslationOutcome = TranslationOutcome.SUCCESS,
        errorCode: String? = null,
        batchOverflowFallback: Boolean = false,
        reads: Map<Int, OcrResult> = emptyMap(),
        droppedReads: Map<Int, String> = emptyMap()
    ) = PipelineResult(
        typesetBubbles = emptyList(),
        translationResult = TranslationResult(bubbles, rawResponse, 5_700L, outcome, errorCode, batchOverflowFallback),
        pageWidth = 1080,
        pageHeight = 2340,
        totalTimeMs = 9_000L,
        timeToFirstBubbleMs = 4_100L,
        stageTimesMs = linkedMapOf(
            Stage.BUBBLE_DETECTION to 350L,
            Stage.OCR to 2_400L,
            Stage.CONTEXT_ASSEMBLY to 50L,
            Stage.TRANSLATION to 6_200L
        ),
        bubbleBounds = bounds,
        reads = reads,
        droppedReads = droppedReads,
        typesetMs = 12L
    )

    private val twoBubblePage = page(
        bubbles = listOf(
            TranslatedBubble(0, "こんにちは", "Hello", answered = true),
            TranslatedBubble(1, "さようなら", "Goodbye", answered = true)
        ),
        bounds = linkedMapOf(0 to floatArrayOf(10f, 20f, 110f, 220f), 1 to floatArrayOf(300f, 40f, 420f, 260f)),
        rawResponse = "[0] Hello\n[1] Goodbye"
    )

    private fun report(page: PipelineResult, recalled: Boolean = false, boxes: List<PageBox> = emptyList()) =
        pageReportFiles(capture, page, settings, recalled, origin, boxes)

    private fun json(files: Map<String, ByteArray>): JsonObject =
        JsonParser().parse(String(files.getValue("page.json"))).asJsonObject

    private fun JsonObject.bubble(index: Int): JsonObject = getAsJsonArray("bubbles")[index].asJsonObject

    @Test
    fun `a report holds the capture, the page record and the raw reply`() {
        val files = report(twoBubblePage)

        assertEquals(listOf("capture.png", "page.json", "reply.txt"), files.keys.toList())
        assertArrayEquals(capture, files.getValue("capture.png"))
        assertEquals("[0] Hello\n[1] Goodbye", String(files.getValue("reply.txt")))
    }

    @Test
    fun `a normal page records each bubble's bounds, OCR text, translation and answer`() {
        val recorded = json(report(twoBubblePage))
        val first = recorded.bubble(0)

        assertEquals(0, first["id"].asInt)
        assertEquals(listOf(10f, 20f, 110f, 220f), first.getAsJsonArray("bounds").map { it.asFloat })
        assertEquals("こんにちは", first["ocrText"].asString)
        assertEquals("Hello", first["translation"].asString)
        assertTrue(first["answered"].asBoolean)
        assertEquals(2, recorded.getAsJsonArray("bubbles").size())
    }

    @Test
    fun `a bubble's source text is recorded only where the glossary changed it`() {
        val recorded = json(report(page(
            bubbles = listOf(
                TranslatedBubble(0, "ルフィだ", "It's Luffy", answered = true, sourceText = "Luffyだ"),
                TranslatedBubble(1, "さようなら", "Goodbye", answered = true)
            ),
            bounds = linkedMapOf(0 to floatArrayOf(10f, 20f, 110f, 220f), 1 to floatArrayOf(300f, 40f, 420f, 260f)),
            rawResponse = ""
        )))

        assertEquals("ルフィだ", recorded.bubble(0)["ocrText"].asString)
        assertEquals("Luffyだ", recorded.bubble(0)["sourceText"].asString)
        assertEquals(JsonNull.INSTANCE, recorded.bubble(1)["sourceText"])
    }

    @Test
    fun `a normal page records the settings that made it`() {
        val recorded = json(report(twoBubblePage)).getAsJsonObject("settings")

        assertEquals("qwen2.5-1.5b", recorded["translationModel"].asString)
        assertEquals("bubble-detector", recorded["detectionModel"].asString)
        assertEquals("manga-ocr", recorded["ocrModel"].asString)
        assertEquals(0.3f, recorded.getAsJsonObject("generation")["temperature"].asFloat)
        assertEquals(256, recorded.getAsJsonObject("generation")["maxTokens"].asInt)
        assertEquals(4, recorded.getAsJsonObject("runtime")["threads"].asInt)
        assertEquals(2048, recorded.getAsJsonObject("runtime")["contextTokens"].asInt)
        assertEquals(0.25f, recorded["detectionThreshold"].asFloat)
        assertEquals(1.2f, recorded["fontScale"].asFloat)
        assertEquals("JAPANESE", recorded["sourceLanguage"].asString)
        assertEquals("RIGHT_TO_LEFT", recorded["readingDirection"].asString)
        assertEquals("SPANISH", recorded["targetLanguage"].asString)
    }

    @Test
    fun `a page records the source language it was read from`() {
        val recorded = json(
            pageReportFiles(capture, twoBubblePage, settings.copy(sourceLanguage = SourceLanguage.KOREAN), false, origin)
        ).getAsJsonObject("settings")

        assertEquals("KOREAN", recorded["sourceLanguage"].asString)
    }

    @Test
    fun `a page records its effective reading direction`() {
        val chineseDefault = PageSettings(
            translationModel = settings.translationModel,
            detectionModel = settings.detectionModel,
            ocrModel = settings.ocrModel,
            generation = settings.generation,
            runtime = settings.runtime,
            detectionThreshold = settings.detectionThreshold,
            fontScale = settings.fontScale,
            sourceLanguage = SourceLanguage.CHINESE,
            targetLanguage = settings.targetLanguage,
            glossary = settings.glossary
        )
        val chineseOverride = chineseDefault.copy(readingDirection = ReadingDirection.RIGHT_TO_LEFT)

        val defaultRecorded = json(pageReportFiles(capture, twoBubblePage, chineseDefault, false, origin)).getAsJsonObject("settings")
        val overrideRecorded = json(pageReportFiles(capture, twoBubblePage, chineseOverride, false, origin)).getAsJsonObject("settings")

        assertEquals("LEFT_TO_RIGHT", defaultRecorded["readingDirection"].asString)
        assertEquals("RIGHT_TO_LEFT", overrideRecorded["readingDirection"].asString)
    }

    @Test
    fun `a page records which translator made it, and the server's model only for a server page`() {
        val onPhone = json(report(twoBubblePage)).getAsJsonObject("settings")
        val onServer = json(
            pageReportFiles(capture, twoBubblePage, settings.copy(translator = Translator.NETWORK_ID, serverModel = "qwen2.5:7b"), false, origin)
        ).getAsJsonObject("settings")

        assertEquals("on-device", onPhone["translator"].asString)
        assertEquals(JsonNull.INSTANCE, onPhone["serverModel"])
        assertEquals("network", onServer["translator"].asString)
        assertEquals("qwen2.5:7b", onServer["serverModel"].asString)
    }

    @Test
    fun `a page from another translator records that translator's id`() {
        val recorded = json(pageReportFiles(capture, twoBubblePage, settings.copy(translator = "third"), false, origin)).getAsJsonObject("settings")

        assertEquals("third", recorded["translator"].asString)
        assertEquals(JsonNull.INSTANCE, recorded["serverModel"])
    }

    @Test
    fun `the recorded settings are exactly these, so no server address can reach a report`() {
        val recorded = json(report(twoBubblePage)).getAsJsonObject("settings")

        assertEquals(
            setOf(
                "translator", "serverModel", "translationModel", "detectionModel", "ocrModel", "generation", "runtime",
                "detectionThreshold", "fontScale", "sourceLanguage", "readingDirection", "targetLanguage", "glossary"
            ),
            recorded.keySet()
        )
    }

    @Test
    fun `a drawn bubble records how it was typeset and an undrawn one records nothing`() {
        val oval = floatArrayOf(0f, 10f, 120f, 230f)
        val drawn = twoBubblePage.copy(
            typesetBubbles = listOf(
                TypesetBubble(0, "Hello", "こんにちは", 24f, listOf("Hello"), oval, shape = BalloonShape(oval, ellipse = true), grown = true)
            )
        )

        val recorded = json(report(drawn))

        val typeset = recorded.bubble(0).getAsJsonObject("typeset")
        assertEquals(24f, typeset["fontSize"].asFloat)
        assertEquals(listOf("Hello"), typeset.getAsJsonArray("lines").map { it.asString })
        assertEquals("ellipse", typeset["shape"].asString)
        assertEquals(true, typeset["grown"].asBoolean)
        assertEquals(JsonNull.INSTANCE, recorded.bubble(1)["typeset"])
    }

    @Test
    fun `a normal page records its timings, outcome, build and device`() {
        val recorded = json(report(twoBubblePage))
        val timings = recorded.getAsJsonObject("timings")

        assertEquals(9_000L, timings["totalMs"].asLong)
        assertEquals(4_100L, timings["timeToFirstBubbleMs"].asLong)
        assertEquals(5_700L, timings["translationCallMs"].asLong)
        assertEquals(12L, timings["typesetMs"].asLong)
        assertEquals(
            mapOf("BUBBLE_DETECTION" to 350L, "OCR" to 2_400L, "CONTEXT_ASSEMBLY" to 50L, "TRANSLATION" to 6_200L),
            timings.getAsJsonObject("stagesMs").entrySet().associate { it.key to it.value.asLong }
        )
        assertEquals("SUCCESS", recorded["outcome"].asString)
        assertEquals(JsonNull.INSTANCE, recorded["errorCode"])
        assertFalse(recorded["batchOverflowFallback"].asBoolean)
        assertFalse(recorded["recalled"].asBoolean)
        assertEquals("1.0", recorded["appVersion"].asString)
        assertEquals("samsung SM-S911B", recorded["device"].asString)
    }

    @Test
    fun `a successful call with a missing answer is visibly partial`() {
        val missing = TranslatedBubble(1, "さようなら", "さようなら", answered = false)
        val result = twoBubblePage.translationResult
        val partial = twoBubblePage.copy(translationResult = result.copy(
            translations = listOf(result.translations.first(), missing)
        ))
        val recorded = json(report(partial))
        assertEquals("SUCCESS", recorded["outcome"].asString)
        assertEquals("PARTIAL", recorded["answerCoverage"].asString)
        assertEquals(listOf(1), recorded.getAsJsonArray("unansweredIds").map { it.asInt })
        assertEquals("COMPLETE", json(report(twoBubblePage))["answerCoverage"].asString)
    }

    @Test
    fun `no requests differ from a failed call with no answers`() {
        val empty = page(emptyList(), emptyMap(), "")
        assertEquals("NO_REQUESTS", json(report(empty))["answerCoverage"].asString)
        val failed = page(
            listOf(TranslatedBubble(1, "あ", "あ", answered = false)),
            mapOf(1 to floatArrayOf(1f, 2f, 3f, 4f)), "", TranslationOutcome.ERROR
        )
        val recorded = json(report(failed))
        assertEquals("ERROR", recorded["outcome"].asString)
        assertEquals("NONE", recorded["answerCoverage"].asString)
    }

    @Test
    fun `a partial page marks unanswered and unread bubbles and keeps its error`() {
        val partial = page(
            bubbles = listOf(
                TranslatedBubble(0, "こんにちは", "Hello", answered = true),
                TranslatedBubble(1, "さようなら", "さようなら", answered = false)
            ),
            bounds = linkedMapOf(
                0 to floatArrayOf(10f, 20f, 110f, 220f),
                1 to floatArrayOf(300f, 40f, 420f, 260f),
                2 to floatArrayOf(500f, 600f, 560f, 700f)
            ),
            rawResponse = "[0] Hello",
            outcome = TranslationOutcome.TIMEOUT,
            errorCode = "deadline"
        )

        val recorded = json(report(partial))

        assertEquals("TIMEOUT", recorded["outcome"].asString)
        assertEquals(listOf(1), recorded.getAsJsonArray("unansweredIds").map { it.asInt })
        assertEquals("deadline", recorded["errorCode"].asString)
        val unanswered = recorded.bubble(1)
        assertEquals("さようなら", unanswered["ocrText"].asString)
        assertEquals(JsonNull.INSTANCE, unanswered["translation"])
        assertFalse(unanswered["answered"].asBoolean)
        val unread = recorded.bubble(2)
        assertEquals(2, unread["id"].asInt)
        assertEquals(JsonNull.INSTANCE, unread["ocrText"])
        assertEquals(JsonNull.INSTANCE, unread["translation"])
        assertFalse(unread["answered"].asBoolean)
    }

    @Test
    fun `a skipped unsure read is recorded with its text and confidence`() {
        val gated = page(
            bubbles = listOf(TranslatedBubble(0, "こんにちは", "Hello", answered = true)),
            bounds = linkedMapOf(0 to floatArrayOf(10f, 20f, 110f, 220f), 1 to floatArrayOf(300f, 40f, 420f, 260f)),
            rawResponse = "[0] Hello",
            reads = linkedMapOf(
                0 to OcrResult("こんにちは", 0.998f, floatArrayOf()),
                1 to OcrResult("よくラるって", 0.738f, floatArrayOf())
            )
        )

        val recorded = json(report(gated))

        val read = recorded.bubble(0)
        assertEquals(0.998f, read["ocrConfidence"].asFloat)
        assertFalse(read["skipped"].asBoolean)
        val skipped = recorded.bubble(1)
        assertEquals("よくラるって", skipped["ocrText"].asString)
        assertEquals(0.738f, skipped["ocrConfidence"].asFloat)
        assertTrue(skipped["skipped"].asBoolean)
        assertEquals(JsonNull.INSTANCE, skipped["translation"])
        assertFalse(skipped["answered"].asBoolean)
    }

    @Test
    fun `a read with no Japanese keeps its OCR text, marked dropped, apart from an empty read`() {
        val labelled = page(
            bubbles = listOf(TranslatedBubble(0, "こんにちは", "Hello", answered = true)),
            bounds = linkedMapOf(
                0 to floatArrayOf(10f, 20f, 110f, 220f),
                1 to floatArrayOf(0f, 0f, 300f, 60f),
                2 to floatArrayOf(500f, 600f, 560f, 700f)
            ),
            rawResponse = "[0] Hello",
            droppedReads = mapOf(1 to "Sep15.2.50AN")
        )

        val recorded = json(report(labelled))

        assertFalse(recorded.bubble(0)["ocrDropped"].asBoolean)
        val dropped = recorded.bubble(1)
        assertEquals("Sep15.2.50AN", dropped["ocrText"].asString)
        assertTrue(dropped["ocrDropped"].asBoolean)
        assertEquals(JsonNull.INSTANCE, dropped["translation"])
        assertFalse(dropped["answered"].asBoolean)
        val empty = recorded.bubble(2)
        assertEquals(JsonNull.INSTANCE, empty["ocrText"])
        assertFalse(empty["ocrDropped"].asBoolean)
    }

    @Test
    fun `a batch-overflow page says it was answered per line`() {
        val overflowed = page(
            bubbles = listOf(TranslatedBubble(0, "こんにちは", "Hello", answered = true)),
            bounds = linkedMapOf(0 to floatArrayOf(10f, 20f, 110f, 220f)),
            rawResponse = "Hello",
            batchOverflowFallback = true
        )

        assertTrue(json(report(overflowed))["batchOverflowFallback"].asBoolean)
    }

    @Test
    fun `a recalled page describes its original translation`() {
        val files = report(twoBubblePage, recalled = true)
        val recorded = json(files)

        assertTrue(recorded["recalled"].asBoolean)
        assertEquals("Hello", recorded.bubble(0)["translation"].asString)
        assertEquals(9_000L, recorded.getAsJsonObject("timings")["totalMs"].asLong)
        assertEquals("[0] Hello\n[1] Goodbye", String(files.getValue("reply.txt")))
    }

    @Test
    fun `a region page lists its box with its bounds, how it was found and its timings, and marks each bubble with it`() {
        val box = PageBox(floatArrayOf(0f, 10f, 500f, 300f), RegionFound.DETECTED, twoBubblePage)

        val files = report(twoBubblePage, boxes = listOf(box))
        val recorded = json(files)
        val listed = recorded.getAsJsonArray("boxes").single().asJsonObject

        assertEquals(listOf(0f, 10f, 500f, 300f), listed.getAsJsonArray("bounds").map { it.asFloat })
        assertEquals("detected", listed["found"].asString)
        assertEquals(recorded.getAsJsonObject("timings"), listed.getAsJsonObject("timings"))
        assertEquals(listOf(0, 0), recorded.getAsJsonArray("bubbles").map { it.asJsonObject["box"].asInt })
        assertEquals("[0] Hello\n[1] Goodbye", String(files.getValue("reply.txt")))
    }

    /** A box read as one bubble is a bubble the detector missed. */
    @Test
    fun `a region read as one bubble says its box fell back`() {
        val box = PageBox(floatArrayOf(0f, 10f, 500f, 300f), RegionFound.FALLBACK, twoBubblePage)

        assertEquals("fallback", json(report(twoBubblePage, boxes = listOf(box))).getAsJsonArray("boxes").single().asJsonObject["found"].asString)
    }

    @Test
    fun `a full-screen page lists no boxes and marks no bubble with one`() {
        val recorded = json(report(twoBubblePage))

        assertEquals(0, recorded.getAsJsonArray("boxes").size())
        assertTrue(recorded.getAsJsonArray("bubbles").none { it.asJsonObject.has("box") })
    }

    private fun oneBubbleRegion(id: Int, text: String, x: Float) = page(
        bubbles = listOf(TranslatedBubble(id, "もう一つ", text, answered = true)),
        bounds = linkedMapOf(id to floatArrayOf(x, 400f, x + 80f, 520f)),
        rawResponse = "[$id] $text"
    )

    @Test
    fun `a page two regions joined lists both boxes, marks only their bubbles and writes each box's reply after the page's`() {
        val first = PageBox(floatArrayOf(0f, 380f, 300f, 540f), RegionFound.DETECTED, oneBubbleRegion(2, "Again", x = 10f))
        val second = PageBox(floatArrayOf(400f, 380f, 700f, 540f), RegionFound.FALLBACK, oneBubbleRegion(3, "Once more", x = 410f))
        val joined = joinRegion(joinRegion(twoBubblePage, first.result), second.result)

        val files = report(joined, boxes = listOf(first, second))
        val recorded = json(files)

        assertEquals(listOf("detected", "fallback"), recorded.getAsJsonArray("boxes").map { it.asJsonObject["found"].asString })
        assertEquals(listOf(null, null, 0, 1), recorded.getAsJsonArray("bubbles").map { it.asJsonObject["box"]?.asInt })
        assertEquals(
            "[0] Hello\n[1] Goodbye\n--- box 0 ---\n[2] Again\n--- box 1 ---\n[3] Once more",
            String(files.getValue("reply.txt"))
        )
    }

    /** A page that began as a region has that box's reply as its own, so it is written once. */
    @Test
    fun `a region joined to a region writes the first box's reply once`() {
        val first = PageBox(floatArrayOf(0f, 10f, 500f, 300f), RegionFound.DETECTED, twoBubblePage)
        val second = PageBox(floatArrayOf(0f, 380f, 300f, 540f), RegionFound.DETECTED, oneBubbleRegion(2, "Again", x = 10f))

        val files = report(joinRegion(twoBubblePage, second.result), boxes = listOf(first, second))

        assertEquals("[0] Hello\n[1] Goodbye\n--- box 1 ---\n[2] Again", String(files.getValue("reply.txt")))
    }

    /** A region's fingerprint is the whole screen's, so only a page that began there may be recalled for it. */
    @Test
    fun `a page began on the whole screen unless every bubble on it is a box's`() {
        val region = PageBox(floatArrayOf(0f, 380f, 300f, 540f), RegionFound.DETECTED, oneBubbleRegion(2, "Again", x = 10f))
        val alone = PageBox(floatArrayOf(0f, 10f, 500f, 300f), RegionFound.DETECTED, twoBubblePage)

        assertTrue(beganOnWholeScreen(twoBubblePage, boxes = emptyList()))
        assertTrue(beganOnWholeScreen(joinRegion(twoBubblePage, region.result), listOf(region)))
        assertFalse(beganOnWholeScreen(twoBubblePage, listOf(alone)))
        assertFalse(beganOnWholeScreen(joinRegion(twoBubblePage, region.result), listOf(alone, region)))
    }
}
