package com.yomu.app.service

import com.yomu.app.translation.PageActionOutcome
import com.yomu.core.TranslatableBubble
import com.yomu.core.TranslatablePage
import com.yomu.pipeline.PipelineResult

/**
 * The page on screen as a translator's page action gets it (#670): each bubble of [result] with the text OCR read, in
 * reading order, in the page's target language. A bubble with no text is left out, and a page with none has no panels.
 */
internal fun onScreenPage(result: PipelineResult): TranslatablePage {
    val bubbles = result.translationResult.translations
        .filter { it.originalText.isNotBlank() }
        .map { TranslatableBubble(it.bubbleId, it.originalText) }
    return TranslatablePage(listOf(bubbles).filter { it.isNotEmpty() }, result.translationResult.targetLanguage)
}

/** What the status line shows for [say]: its line, and its tap action's label on a line of its own, as `pageEnd` does. */
internal fun statusLine(say: PageActionOutcome.Say): String = listOfNotNull(say.line, say.action?.label).joinToString("\n")
