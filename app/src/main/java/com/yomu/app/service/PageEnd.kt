package com.yomu.app.service

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.app.translation.ReaderAction
import com.yomu.app.translation.Translator
import com.yomu.pipeline.PipelineResult
import com.yomu.pipeline.NO_BUBBLES_FOUND

/**
 * How a finished page ends on screen: [shown] is the page to draw, or null when there is none worth drawing;
 * [failure] is the reader's message for its error, or null when there is none; [statusLine] is the text left
 * on the status line, or null when nothing needs saying; [action] is what tapping the status line does, or null when
 * the line is not for tapping; [switchesAutoModeOff] is whether the page switches auto mode off (#573).
 */
internal data class PageEnd(
    val shown: PipelineResult?,
    val failure: String?,
    val statusLine: String?,
    val action: ReaderAction? = null,
    val switchesAutoModeOff: Boolean = false
)

/**
 * What a box just drawn says until the reader has opened one for an edit (#608). With [touchExploration], a screen
 * reader's, a double-tap reaches the button as a click, so the hint names the action the button offers instead.
 */
internal fun boxEditHint(resources: Resources, touchExploration: Boolean): String =
    if (touchExploration) resources.getString(R.string.service_box_edit_hint_screen_reader, resources.getString(R.string.overlay_adjust_box))
    else resources.getString(R.string.service_box_edit_hint)

/**
 * How a page that stopped before the pipeline gave a result ends: [statusLine] is what the status line says, or null
 * when nothing needs saying; [switchesAutoModeOff] is whether the page switches auto mode off.
 */
internal data class StoppedPage(val statusLine: String?, val switchesAutoModeOff: Boolean)

/**
 * How [result] ends on screen. Its failure is the message [translator], the translator that took the page, gives
 * for its error code, whatever the outcome, else the phone's own message (#509). A failed page is drawn only when
 * at least one bubble was answered, as a server that failed mid-reply keeps the bubbles it streamed. A message with an
 * action puts its label on the status line's last line (#534). A page with no failure also carries [translator]'s
 * note, on its own line under the untranslated count (#557); a failure keeps the status line to itself, save for
 * saying auto mode is off when [autoModeOn], since a failed page switches it off (#573). A [region] with nothing left to
 * translate says so, since a tighter box may read (#575); that is no failure. A kept box auto mode read on a page it
 * turned to, [byAutoMode], says nothing then: the box may simply hold no text on that page (#582). A page with no
 * failure ends on [boxEditHint] when given, on a line of its own (#608).
 */
internal fun pageEnd(
    resources: Resources,
    result: PipelineResult?,
    translator: Translator?,
    autoModeOn: Boolean = false,
    region: Boolean = false,
    byAutoMode: Boolean = false,
    boxEditHint: String? = null
): PageEnd {
    val translation = result?.translationResult
    val message = translation?.errorCode?.let { translator?.readerMessage(it) }
    val failure = translation?.let { page -> message?.text ?: page.readerFailure(resources) }
    val shown = result?.takeIf { failure == null || it.translationResult.translations.any { bubble -> bubble.answered } }
    // A null result has no failure here: the pipeline already put its own "Failed: …" on the status line.
    val offNotice = resources.getString(R.string.service_auto_mode_off).takeIf { autoModeOn }
    val failureLine = failure?.let { text ->
        listOfNotNull(if (shown != null) text else resources.getString(R.string.service_page_failed, text), offNotice).joinToString("\n")
    }
    val statusLine = failureLine ?: shown?.let {
        // A region whose bubbles all failed OCR's gates says nothing was readable.
        val lines = if (region && it.translationResult.translations.isEmpty()) {
            listOfNotNull(resources.getString(R.string.service_nothing_readable).takeUnless { byAutoMode })
        } else {
            listOfNotNull(it.translationResult.untranslatedNotice(resources), translator?.pageNote())
        }
        (lines + listOfNotNull(boxEditHint)).joinToString("\n").ifEmpty { null }
    }
    val action = message?.action
    return PageEnd(shown, failure, action?.let { "$statusLine\n${it.label}" } ?: statusLine, action, failure != null && autoModeOn)
}

/**
 * How a page stopped by [reason] ends. A page that began with [autoModeOn] switches auto mode off, which the line
 * says (#573), unless it found no bubbles: auto mode reacts to any screen that settles, so that is no failure, and a
 * page auto mode started, [byAutoMode], then draws nothing. A page the reader tapped says so as it always has.
 */
internal fun stoppedPage(resources: Resources, reason: String, autoModeOn: Boolean, byAutoMode: Boolean): StoppedPage {
    val failed = resources.getString(R.string.service_page_failed, pipelineMessage(resources, reason))
    if (reason == NO_BUBBLES_FOUND) return StoppedPage(failed.takeUnless { byAutoMode }, switchesAutoModeOff = false)
    val line = listOfNotNull(failed, resources.getString(R.string.service_auto_mode_off).takeIf { autoModeOn }).joinToString("\n")
    return StoppedPage(line, switchesAutoModeOff = autoModeOn)
}
