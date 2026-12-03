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
