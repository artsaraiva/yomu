package com.yomu.app.ui.settings

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.translation.FitGrade
import com.yomu.app.translation.Translator
import com.yomu.core.toFileSizeString

/*
 * The Translator page's sides (#548), each keyed by the id of the translator it hands the pages to: the phone's, any a
 * registered translator adds (#567), then the server's. The one that takes the next page is the translator (ADR-0023).
 */

private const val PHONE = Translator.ON_DEVICE_ID
private const val SERVER = Translator.NETWORK_ID

/** The page's sides in order, given the translator ids of the [registered] ones. */
internal fun pageSides(registered: List<String>): List<String> = listOf(PHONE) + registered.filterNot { it == PHONE || it == SERVER } + SERVER

/** What [side]'s segment says; [registered] maps each registered side to its label. */
internal fun sideLabel(resources: Resources, side: String, registered: Map<String, String> = emptyMap()): String = when (side) {
    PHONE -> resources.getString(R.string.translator_side_phone)
    SERVER -> resources.getString(R.string.translator_side_server)
    else -> registered[side] ?: side
}

/** The side the page opens on: the one whose translator takes the next page, else the phone's. */
internal fun openingSide(activeTranslator: String, sides: List<String>): String = activeTranslator.takeIf { it in sides } ?: PHONE

/**
 * What [side] says while [activeTranslator] has the pages instead, or null when it is that side's own. The reader can
 * look at a side before it is able to translate, so the page never lets the control alone claim who translates.
 */
internal fun sideNote(
    resources: Resources,
    side: String,
    activeTranslator: String,
    serverReady: Boolean,
    registered: Map<String, String> = emptyMap()
): String? {
    if (side == activeTranslator) return null
    val holder = registered[activeTranslator]
    return when (side) {
        PHONE -> when {
            activeTranslator == SERVER -> resources.getString(R.string.translator_note_phone_server_has)
            holder != null -> resources.getString(R.string.translator_note_phone_other_has, holder)
            else -> resources.getString(R.string.translator_note_phone_unknown_has)
        }
        SERVER -> when {
            activeTranslator == PHONE && serverReady -> resources.getString(R.string.translator_note_server_ready_phone_has)
            activeTranslator == PHONE -> resources.getString(R.string.translator_note_server_phone_has)
            serverReady && holder != null -> resources.getString(R.string.translator_note_server_ready_other_has, holder)
            serverReady -> resources.getString(R.string.translator_note_server_ready_unknown_has)
            holder != null -> resources.getString(R.string.translator_note_server_other_has, holder)
            else -> resources.getString(R.string.translator_note_server_unknown_has)
        }
        else -> {
            val label = sideLabel(resources, side, registered)
            when {
                activeTranslator == PHONE -> resources.getString(R.string.translator_note_side_phone_has, label)
                activeTranslator == SERVER -> resources.getString(R.string.translator_note_side_server_has, label)
                holder != null -> resources.getString(R.string.translator_note_side_other_has, holder, label)
                else -> resources.getString(R.string.translator_note_side_unknown_has, label)
            }
        }
    }
}

/**
 * The phone's translation models as the Translator page groups them, each in the order listed: the ones [downloaded],
 * the ones offered [toDownload], and the ones [tooBig] for this phone folded behind one row. Every model is in exactly
 * one group, so none is out of reach; the "Show all models" switch decides which models are listed (#593).
 */
internal data class PhoneModels(
    val downloaded: List<SlotDeliverable>,
    val toDownload: List<SlotDeliverable>,
    val tooBig: List<SlotDeliverable>
)

/**
 * Groups [deliverables]. A downloaded model stays downloaded even when it no longer [fits], so it can still be
 * deleted. A model in [busy] (downloading, or waiting to take over) is never folded away, even if it stopped fitting
 * meanwhile, so its Cancel stays in reach.
 */
internal fun phoneModels(
    deliverables: List<SlotDeliverable>,
    statuses: Map<String, ModelStatus>,
    busy: Set<String>,
    fits: (SlotDeliverable) -> Boolean
): PhoneModels {
    val (downloaded, rest) = deliverables.partition { statuses[it.id] == ModelStatus.READY }
    val (toDownload, tooBig) = rest.partition { fits(it) || it.id in busy }
    return PhoneModels(downloaded, toDownload, tooBig)
}

/** The two tags on a model's card: how fast it is and the languages it writes. */
internal fun modelTags(resources: Resources, deliverable: SlotDeliverable): List<String> = listOfNotNull(
    resources.getString(deliverable.speed.label),
    deliverable.languageLabel(resources)
)

internal fun downloadedLine(resources: Resources, deliverable: SlotDeliverable, inUse: Boolean, languageBlock: String?, grade: FitGrade): String = listOfNotNull(
    deliverableStatus(resources, ModelStatus.READY, null, inUse, pending = false),
    deliverable.sizeBytes.toFileSizeString(),
    fitWarning(resources, grade),
    languageBlock
).joinToString(" · ")

/**
 * What a model that isn't downloaded says under its name: its download's state, a fit that isn't Comfortable, or why it
 * can't be picked. Null for none.
 */
internal fun downloadNote(
    resources: Resources,
    status: ModelStatus?,
    progress: Int?,
    pending: Boolean,
    languageBlock: String?,
    grade: FitGrade
): String? = listOfNotNull(
    deliverableStatus(resources, status, progress, selected = false, pending).takeIf { progress != null || pending || status == ModelStatus.ERROR },
    fitWarning(resources, grade),
    languageBlock
).joinToString(" · ").ifEmpty { null }

/** What a model's detail lists: the facts its card leaves out. */
internal fun modelFacts(resources: Resources, deliverable: SlotDeliverable, grade: FitGrade): List<String> = listOfNotNull(
    deliverable.sizeBytes.toFileSizeString(),
    resources.getString(R.string.translator_licence, deliverable.licence),
    resources.getString(R.string.translator_experimental).takeIf { deliverable.experimental },
    when (grade) {
        FitGrade.COMFORTABLE -> null
        FitGrade.TIGHT -> tightFitLabel(resources)
        FitGrade.WONT_FIT -> resources.getString(R.string.translator_fit_wont_fit_detail)
    }
)

internal fun tooBigLabel(resources: Resources, count: Int): String = resources.getQuantityString(R.plurals.translator_too_big, count, count)
