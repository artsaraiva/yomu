package com.yomu.app.service

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.core.ERROR_ENGLISH_ONLY
import com.yomu.core.ERROR_MODEL_MISSING
import com.yomu.core.TranslationOutcome
import com.yomu.pipeline.NO_BUBBLES_FOUND
import com.yomu.pipeline.translation.TranslationResult

/** The pipeline's own English messages that reach the reader, each with the string that says it in the reader's words. */
private val PIPELINE_MESSAGES = mapOf(
    NO_BUBBLES_FOUND to R.string.service_no_bubbles_found,
    "Part of the reading kit is missing. Open Yomu to finish setup." to R.string.service_reading_kit_missing,
    "Couldn't load the reading kit. Try again." to R.string.service_reading_kit_load_failed
)

/** [message], a pipeline error, as the reader reads it; one the app doesn't know (an exception's own) stays as it is. */
internal fun pipelineMessage(resources: Resources, message: String): String =
    PIPELINE_MESSAGES[message]?.let(resources::getString) ?: message

/** The phone's own message for this page's error, or null when it has none: the reader's words for pipeline's `readerFailure`. */
internal fun TranslationResult.readerFailure(resources: Resources): String? = when {
    errorCode == ERROR_ENGLISH_ONLY -> resources.getString(R.string.service_model_english_only)
    outcome != TranslationOutcome.NOT_LOADED -> null
    errorCode == ERROR_MODEL_MISSING -> resources.getString(R.string.service_model_missing)
    else -> resources.getString(R.string.service_model_load_failed, errorCode ?: "not_ready")
}

/** How many bubbles went untranslated, or null when none did: the reader's words for pipeline's `untranslatedNotice`. */
internal fun TranslationResult.untranslatedNotice(resources: Resources): String? {
    val unanswered = translations.count { !it.answered }
    return if (unanswered == 0) null
    else resources.getQuantityString(R.plurals.service_untranslated_notice, translations.size, unanswered, translations.size)
}
