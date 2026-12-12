package com.yomu.app.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Divider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yomu.app.service.LanguageSwitch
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

/** What the source-language offer dialog explains when the model in use cannot read the chosen source (ADR-0027). */
internal fun sourceLanguageOfferText(offer: LanguageSwitch.SourceOffer): String {
    val current = offer.current
    val model = offer.model
    val download = if (offer.downloadBytes > 0) {
        " It downloads ${offer.downloadBytes.toFileSizeString()} first."
    } else {
        " It's already on this phone."
    }
    return if (current != null && model != null) {
        "${current.name} can't read ${offer.language.promptName}. ${model.name} can read ${offer.language.promptName}.$download"
    } else {
        "Reading ${offer.language.promptName} needs the ${offer.language.promptName} text reader.$download"
    }
}

/** Every surface that chooses a source language asks the same thing when the model in use cannot read it (ADR-0027). */
@Composable
internal fun SourceLanguageOfferDialog(
    offer: LanguageSwitch.SourceOffer,
    keep: SourceLanguage,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val title = offer.model?.let { "Switch to ${it.name}?" } ?: "Download ${offer.language.promptName} text reader?"
    PaperDialog(
        title = title,
        onDismissRequest = onDecline,
        confirm = DialogAction("Switch", onClick = onAccept),
        dismiss = listOf(DialogAction("Keep ${keep.promptName}", onClick = onDecline))
    ) { Text(sourceLanguageOfferText(offer)) }
}
