package com.yomu.app.service

import android.graphics.RectF
import com.yomu.pipeline.PipelineResult

/**
 * Whether a region drawn on a frame fingerprinted [frozen], under [settings], joins [lastPage] rather than being drawn
 * alone (#579): the frame must show the last page's screen by page recall's strict test, and every setting must match,
 * so a joined page never mixes two languages or two models.
 */
fun joinsLastPage(frozen: PageFingerprint, settings: PageSettings, lastPage: PageRecord?): Boolean =
    lastPage != null && lastPage.settings == settings && lastPage.fingerprint.matches(frozen)

/**
 * The glyph boxes of the bubbles this page drew a translation over. A bubble it skipped as unsure or left unanswered
 * still shows its Japanese, so a region joining the page reads it again.
 */
fun PipelineResult.drawnGlyphBoxes(): List<RectF> =
    typesetBubbles.mapNotNull { bubble -> bubbleBounds[bubble.bubbleId]?.let { RectF(it[0], it[1], it[2], it[3]) } }

/**
 * [page] with [region]'s bubbles added after its own, so its translations keep their stacking and never change. The ids
 * are unique, as the region numbered on after the page's. Size, timings, reply and outcome stay the page's own run's: the
 * region's are kept in its box.
 */
fun joinRegion(page: PipelineResult, region: PipelineResult): PipelineResult = page.copy(
    typesetBubbles = page.typesetBubbles + region.typesetBubbles,
    translationResult = page.translationResult.copy(
        translations = page.translationResult.translations + region.translationResult.translations
    ),
    bubbleBounds = page.bubbleBounds + region.bubbleBounds,
    reads = page.reads + region.reads,
    droppedReads = page.droppedReads + region.droppedReads
)

/**
 * This last page with [box], a region drawn on its screen, joined to it: the page gains the box's bubbles, and the box
 * follows the earlier ones. Capture and fingerprint stay the page's first, so every box shares the capture's space.
 */
fun PageRecord.joined(box: PageBox): PageRecord =
    PageRecord(capture, fingerprint, joinRegion(page, box.result), settings, recalled, boxes + box)

/** The id a region joining this page numbers its bubbles from: one past the highest the page detected. */
fun PipelineResult.nextBubbleId(): Int = (bubbleBounds.keys.maxOrNull() ?: 0) + 1

/**
 * Whether [page] has bubbles of its own, found on the whole screen, beside those of the [boxes] joined to it (#579).
 * A page that began as a region has only its boxes' bubbles, and its first box's run is its own.
 */
fun beganOnWholeScreen(page: PipelineResult, boxes: List<PageBox>): Boolean =
    page.bubbleBounds.keys.any { id -> boxes.none { id in it.result.bubbleBounds } }
