package com.yomu.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Divider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yomu.app.service.LanguageSwitch
import com.yomu.app.ui.home.DATA_LIMIT_WARNING
import com.yomu.app.ui.home.StepWarning
import com.yomu.app.ui.theme.DialogAction
import com.yomu.app.ui.theme.PaperDialog
import com.yomu.app.ui.theme.PaperSheet
import com.yomu.app.ui.theme.PaperSheetRow
import com.yomu.app.ui.theme.SectionLabel
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.core.toFileSizeString

/** The language as Home's Language row, Setup, and the Settings root show it (#631, ADR-0027): what Yomu reads, then writes. */
internal fun languageLabel(source: SourceLanguage, target: TargetLanguage): String =
    "${source.promptName} → ${target.promptName}"

/** [languageLabel], with a pending source language appended while its download is running. */
internal fun languageRowLabel(source: SourceLanguage, target: TargetLanguage, pendingSource: SourceLanguage? = null): String {
    val base = languageLabel(source, target)
    return if (pendingSource != null && pendingSource != source) "$base · ${pendingSource.promptName} when downloaded" else base
}

/**
 * The language sheet Home's Language row and the Settings root both open (ADR-0027). Read from sits above Translate
 * into; tapping either keeps the sheet open so both can be changed in one visit, closing automatically only when a
 * choice opens a model-switch offer dialog ([offerOpen]) or on outside tap / Back.
 */
@Composable
internal fun LanguageSheet(
    source: SourceLanguage,
    target: TargetLanguage,
    sourceUnavailable: (SourceLanguage) -> String?,
    targetUnavailable: (TargetLanguage) -> String?,
    onChooseSource: (SourceLanguage) -> Unit,
    onChooseTarget: (TargetLanguage) -> Unit,
    onDismiss: () -> Unit,
    offerOpen: Boolean = false
) {
    LaunchedEffect(offerOpen) { if (offerOpen) onDismiss() }
    PaperSheet("Language", onDismiss) {
        SectionLabel("Read from", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        SourceLanguage.entries.forEach { language ->
            val reason = sourceUnavailable(language)
            PaperSheetRow(language.promptName, reason, language == source, enabled = reason == null) {
                onChooseSource(language)
            }
        }
        Divider(Modifier.padding(horizontal = 16.dp))
        SectionLabel("Translate into", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        TargetLanguage.entries.forEach { language ->
            val reason = targetUnavailable(language)
            PaperSheetRow(language.promptName, reason, language == target, enabled = reason == null) {
                onChooseTarget(language)
            }
        }
    }
}

/** Every surface that chooses a target language asks the same thing when the model in use writes English only (#338). */
@Composable
internal fun LanguageOfferDialog(offer: LanguageSwitch.Offer, keep: TargetLanguage, onAccept: () -> Unit, onDecline: () -> Unit) {
    val download = if (offer.downloadBytes > 0) " It downloads ${offer.downloadBytes.toFileSizeString()} first." else ""
    PaperDialog(
        title = "Switch to ${offer.model.name}?",
        onDismissRequest = onDecline,
        confirm = DialogAction("Switch", onClick = onAccept),
        dismiss = listOf(DialogAction("Keep ${keep.promptName}", onClick = onDecline))
    ) { Text("${offer.current.name} writes English only. ${offer.model.name} can translate into ${offer.language.promptName}.$download") }
}

/** What the source-language offer dialog explains for an LLM switch, an on-demand OCR pack, or both (ADR-0027). */
internal fun sourceLanguageOfferText(offer: LanguageSwitch.SourceOffer): String {
    val lang = offer.language.promptName
    val current = offer.current
    val model = offer.model
    val size = offer.downloadBytes.toFileSizeString()
    return when {
        current != null && model != null && offer.downloadsOcr && offer.llmDownloadBytes > 0 ->
            "${current.name} can't read $lang. Switching to ${model.name} and adding the $lang text reader downloads $size total."
        current != null && model != null && offer.downloadsOcr ->
            "${current.name} can't read $lang. ${model.name} is already on this phone, and adding the $lang text reader downloads $size."
        current != null && model != null -> {
            val download = if (offer.downloadBytes > 0) " It downloads $size first." else " It's already on this phone."
            "${current.name} can't read $lang. ${model.name} can read $lang.$download"
        }
        else -> "Reading $lang needs the $lang text reader. It downloads $size first."
    }
}

/** Every surface that chooses a source language asks the same thing when an LLM switch and/or OCR pack is needed (ADR-0027). */
@Composable
internal fun SourceLanguageOfferDialog(
    offer: LanguageSwitch.SourceOffer,
    keep: SourceLanguage,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onMeteredNetwork: Boolean = false
) {
    val lang = offer.language.promptName
    val model = offer.model
    val title = when {
        offer.switchesModel && offer.downloadsOcr -> "Read $lang?"
        model != null -> "Switch to ${model.name}?"
        else -> "Download $lang text reader?"
    }
    val confirmLabel = when {
        offer.switchesModel && offer.downloadsOcr -> "Switch and download"
        offer.switchesModel -> "Switch"
        else -> "Download"
    }
    PaperDialog(
        title = title,
        onDismissRequest = onDecline,
        confirm = DialogAction(confirmLabel, onClick = onAccept),
        dismiss = listOf(DialogAction("Keep ${keep.promptName}", onClick = onDecline))
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(sourceLanguageOfferText(offer))
            if (onMeteredNetwork && offer.downloadBytes > 0) StepWarning(DATA_LIMIT_WARNING)
        }
    }
}
