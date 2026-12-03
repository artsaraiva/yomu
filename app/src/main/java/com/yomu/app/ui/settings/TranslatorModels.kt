package com.yomu.app.ui.settings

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
internal fun sideLabel(side: String, registered: Map<String, String> = emptyMap()): String = when (side) {
    PHONE -> "On this phone"
    SERVER -> "Your server"
    else -> registered[side] ?: side
}

/** The side the page opens on: the one whose translator takes the next page, else the phone's. */
internal fun openingSide(activeTranslator: String, sides: List<String>): String = activeTranslator.takeIf { it in sides } ?: PHONE

/**
 * What [side] says while [activeTranslator] has the pages instead, or null when it is that side's own. The reader can
 * look at a side before it is able to translate, so the page never lets the control alone claim who translates.
 */
internal fun sideNote(side: String, activeTranslator: String, serverReady: Boolean, registered: Map<String, String> = emptyMap()): String? {
    if (side == activeTranslator) return null
    val holder = registered[activeTranslator]
    return when (side) {
        PHONE -> when {
            activeTranslator == SERVER -> "Your server translates the pages until you pick a model here."
            holder != null -> "$holder translates the pages until you pick a model here."
            else -> "Another translator has the pages until you pick a model here."
        }
        SERVER -> when {
            activeTranslator == PHONE && serverReady -> "Your server is ready, and pages still translate on this phone."
            activeTranslator == PHONE -> "Pages translate on this phone until your server is connected and a model is picked."
            serverReady -> "Your server is ready, and ${holder ?: "another translator"} still translates the pages."
            else -> "${holder ?: "Another translator"} translates the pages until your server is connected and a model is picked."
        }
        else -> {
            val who = when (activeTranslator) {
                PHONE -> "This phone"
                SERVER -> "Your server"
                else -> holder ?: "Another translator"
            }
            "$who translates the pages until ${sideLabel(side, registered)} can take them."
        }
    }
}

/**
 * The phone's translation models as the Translator page groups them, each in catalog order: the ones [downloaded],
 * the ones offered [toDownload], the rest of those folded behind one row as [more], and the ones [tooBig] for this
 * phone folded behind another. Every model is in exactly one group, so none is out of reach.
 */
internal data class PhoneModels(
    val downloaded: List<SlotDeliverable>,
    val toDownload: List<SlotDeliverable>,
    val more: List<SlotDeliverable>,
    val tooBig: List<SlotDeliverable>
)

private const val OFFERED = 3

/**
 * Groups [deliverables]. A downloaded model stays downloaded even when it no longer [fits], so it can still be
 * deleted. A model in [busy] (downloading, or waiting to take over) or whose download failed is never folded away,
 * even if it stopped fitting meanwhile, so its Cancel stays in reach.
 */
internal fun phoneModels(
    deliverables: List<SlotDeliverable>,
    statuses: Map<String, ModelStatus>,
    busy: Set<String>,
    fits: (SlotDeliverable) -> Boolean
): PhoneModels {
    val (downloaded, rest) = deliverables.partition { statuses[it.id] == ModelStatus.READY }
    val (fitting, tooBig) = rest.partition { fits(it) || it.id in busy }
    val offered = fitting.take(OFFERED).mapTo(mutableSetOf()) { it.id }
    val (toDownload, more) = fitting.partition { it.id in offered || it.id in busy || statuses[it.id] == ModelStatus.ERROR }
    return PhoneModels(downloaded, toDownload, more, tooBig)
}

/** The two tags on a model's card: how fast it is and the languages it writes. */
internal fun modelTags(deliverable: SlotDeliverable): List<String> = listOfNotNull(
    deliverable.speed.label,
    deliverable.languageLabel
)

internal fun downloadedLine(deliverable: SlotDeliverable, inUse: Boolean, languageBlock: String?, grade: FitGrade): String = listOfNotNull(
    deliverableStatus(ModelStatus.READY, null, inUse, pending = false),
    deliverable.sizeBytes.toFileSizeString(),
    fitWarning(grade),
    languageBlock
).joinToString(" · ")

/**
 * What a model that isn't downloaded says under its name: its download's state, a fit that isn't Comfortable, or why it
 * can't be picked. Null for none.
 */
internal fun downloadNote(status: ModelStatus?, progress: Int?, pending: Boolean, languageBlock: String?, grade: FitGrade): String? = listOfNotNull(
    deliverableStatus(status, progress, selected = false, pending).takeIf { progress != null || pending || status == ModelStatus.ERROR },
    fitWarning(grade),
    languageBlock
).joinToString(" · ").ifEmpty { null }

/** What a model's detail lists: the facts its card leaves out. */
internal fun modelFacts(deliverable: SlotDeliverable, grade: FitGrade): List<String> = listOfNotNull(
    deliverable.sizeBytes.toFileSizeString(),
    "Licence: ${deliverable.licence}",
    "Experimental".takeIf { deliverable.experimental },
    when (grade) {
        FitGrade.COMFORTABLE -> null
        FitGrade.TIGHT -> TIGHT_FIT_LABEL
        FitGrade.WONT_FIT -> "Needs more memory than this phone has"
    }
)

internal fun moreLabel(count: Int): String = "Show $count more"

internal fun tooBigLabel(count: Int): String =
    if (count == 1) "1 model needs more memory than this phone has" else "$count models need more memory than this phone has"
