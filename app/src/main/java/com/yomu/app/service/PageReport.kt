package com.yomu.app.service

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.yomu.core.TranslationOutcome
import com.yomu.pipeline.PipelineResult
import com.yomu.pipeline.TranslationPipeline
import com.yomu.pipeline.bubble.RegionFound

/** The build and the phone a reported page ran on. */
data class ReportOrigin(val appVersion: String, val device: String)

/**
 * A box the reader drew, as a page report lists it: its [bounds] in capture pixels as left, top, right, bottom, how its
 * bubbles were [found], and the [result] of reading it, whose timings and bubbles are the box's (#575).
 */
class PageBox(val bounds: FloatArray, val found: RegionFound, val result: PipelineResult)

/**
 * Whether [page] has bubbles of its own, found on the whole screen, beside those of the [boxes] joined to it (#579).
 * A page that began as a region has only its boxes' bubbles, and its first box's run is its own.
 */
fun beganOnWholeScreen(page: PipelineResult, boxes: List<PageBox>): Boolean =
    page.bubbleBounds.keys.any { id -> boxes.none { id in it.result.bubbleBounds } }

private class ReportedBubble(
    val id: Int,
    val bounds: FloatArray,
    val ocrText: String?,
    /** What the model was given in place of [ocrText], or null where the name glossary changed nothing (#327). */
    val sourceText: String?,
    val ocrConfidence: Float?,
    /** OCR was too unsure of the read to send it for translation (#366). */
    val skipped: Boolean,
    /** OCR read [ocrText] but found no Japanese in it, so it was never translated or drawn. */
    val ocrDropped: Boolean,
    val translation: String?,
    val answered: Boolean,
    /** How the drawn translation was laid out; null for a bubble that was not drawn. */
    val typeset: ReportedTypeset?,
    /** The index in the report's boxes of the box this bubble was found in; left out for a full-screen page's own. */
    val box: Int?
)

private class ReportedTypeset(
    val fontSize: Float,
    val lines: List<String>,
    /** "ellipse" or "box" when the lines follow the balloon's interior, null for today's rectangle. */
    val shape: String?
)

private class ReportedTimings(
    val totalMs: Long,
    val timeToFirstBubbleMs: Long?,
    /** The slot's own clock for the model call, without the typesetting the translation stage also does. */
    val translationCallMs: Long,
    /** Render areas plus typesetting, summed over the page; it runs inside the context and translation stages. */
    val typesetMs: Long,
    val stagesMs: Map<TranslationPipeline.Stage, Long>
)

private class ReportedBox(
    val bounds: FloatArray,
    /** "detected", or "fallback" where the box was read as one bubble: a bubble the detector missed. */
    val found: String,
    val timings: ReportedTimings
)

private class ReportedPage(
    val recalled: Boolean,
    val outcome: TranslationOutcome,
    val errorCode: String?,
    val batchOverflowFallback: Boolean,
    val pageWidth: Int,
    val pageHeight: Int,
    val settings: PageSettings,
    val timings: ReportedTimings,
    val appVersion: String,
    val device: String,
    val boxes: List<ReportedBox>,
    val bubbles: List<ReportedBubble>
)

private val gson = GsonBuilder().serializeNulls().disableHtmlEscaping().setPrettyPrinting().create()

/**
 * The files of a page report by name, in zip order: the capture, the page as JSON and the model's raw
 * reply. Every detected bubble is listed, so one OCR never read shows up as a detection with no text, one
 * read with no Japanese in it keeps its text, marked dropped, and one it was unsure of shows its read as skipped.
 * A recalled page is described by the translation it recalled. The reader's [boxes] are listed in the order drawn,
 * and each bubble found in one names it; the capture is always the full frame, so every box and bubble shares its space.
 * The reply of each box joined to the page follows the page's own under a `--- box N ---` line (#579).
 */
fun pageReportFiles(
    capturePng: ByteArray,
    page: PipelineResult,
    settings: PageSettings,
    recalled: Boolean,
    origin: ReportOrigin,
    boxes: List<PageBox> = emptyList()
): Map<String, ByteArray> {
    val translation = page.translationResult
    val translated = translation.translations.associateBy { it.bubbleId }
    val typeset = page.typesetBubbles.associateBy { it.bubbleId }
    val reported = ReportedPage(
        recalled = recalled,
        outcome = translation.outcome,
        errorCode = translation.errorCode,
        batchOverflowFallback = translation.batchOverflowFallback,
        pageWidth = page.pageWidth,
        pageHeight = page.pageHeight,
        settings = settings,
        timings = page.reportedTimings(),
        appVersion = origin.appVersion,
        device = origin.device,
        boxes = boxes.map { ReportedBox(it.bounds, it.found.name.lowercase(), it.result.reportedTimings()) },
        bubbles = page.bubbleBounds.map { (id, bounds) ->
            val bubble = translated[id]
            val read = page.reads[id]
            ReportedBubble(
                id = id,
                bounds = bounds,
                ocrText = bubble?.originalText ?: read?.text ?: page.droppedReads[id],
                sourceText = bubble?.sourceText?.takeIf { it != bubble.originalText },
                ocrConfidence = read?.confidence,
                skipped = read?.unsure == true,
                ocrDropped = id in page.droppedReads,
                translation = bubble?.takeIf { it.answered }?.translatedText,
                answered = bubble?.answered == true,
                typeset = typeset[id]?.let { drawn ->
                    ReportedTypeset(drawn.fontSize, drawn.textLines, drawn.shape?.let { if (it.ellipse) "ellipse" else "box" })
                },
                box = boxes.indexOfFirst { id in it.result.bubbleBounds }.takeIf { it >= 0 }
            )
        }
    )
    return linkedMapOf(
        "capture.png" to capturePng,
        "page.json" to gson.toJson(withoutNullBoxes(gson.toJsonTree(reported).asJsonObject)).toByteArray(),
        "reply.txt" to reply(page, boxes).toByteArray()
    )
}

/** [page]'s raw reply, then each box's joined to it. A page that began as a region has its first box's reply as its own. */
private fun reply(page: PipelineResult, boxes: List<PageBox>): String {
    val joined = boxes.withIndex().drop(if (beganOnWholeScreen(page, boxes)) 0 else 1)
    val sections = joined.map { (index, box) -> "--- box $index ---\n${box.result.translationResult.rawResponse}" }
    return (listOf(page.translationResult.rawResponse) + sections).joinToString("\n")
}

private fun PipelineResult.reportedTimings() =
    ReportedTimings(totalTimeMs, timeToFirstBubbleMs, translationResult.translationTimeMs, typesetMs, stageTimesMs)

/** Every other null is written, so a reader sees the field exists; a full-screen page's bubbles have no box to name. */
private fun withoutNullBoxes(page: JsonObject): JsonObject = page.apply {
    getAsJsonArray("bubbles").forEach { bubble -> with(bubble.asJsonObject) { if (get("box").isJsonNull) remove("box") } }
}
