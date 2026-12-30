package com.yomu.app.ui.settings

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Divider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.service.LanguageSwitch
import com.yomu.app.ui.home.DATA_LIMIT_WARNING
import com.yomu.app.ui.home.StepWarning
import com.yomu.app.ui.inlineLabel
import com.yomu.app.ui.label
import com.yomu.app.ui.theme.DialogAction
import com.yomu.app.ui.theme.PaperDialog
import com.yomu.app.ui.theme.PaperSheet
import com.yomu.app.ui.theme.PaperSheetRow
import com.yomu.app.ui.theme.SectionLabel
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.core.toFileSizeString

/** The language as Home's Language row, Setup, and the Settings root show it (#631, ADR-0027): what Yomu reads, then writes. */
internal fun languageLabel(resources: Resources, source: SourceLanguage, target: TargetLanguage): String =
    resources.getString(R.string.settings_language_pair, resources.getString(source.label), resources.getString(target.label))

/** [languageLabel], with a pending source language appended while its download is running. */
internal fun languageRowLabel(
    resources: Resources,
    source: SourceLanguage,
    target: TargetLanguage,
    pendingSource: SourceLanguage? = null
): String {
    val base = languageLabel(resources, source, target)
    if (pendingSource == null || pendingSource == source) return base
    return resources.getString(R.string.settings_language_pending, base, resources.getString(pendingSource.inlineLabel))
}

/** [languageLabel] in the current configuration's language. */
@Composable
@ReadOnlyComposable
internal fun languageLabel(source: SourceLanguage, target: TargetLanguage): String = languageLabel(resources(), source, target)

/** [languageRowLabel] in the current configuration's language. */
@Composable
@ReadOnlyComposable
internal fun languageRowLabel(source: SourceLanguage, target: TargetLanguage, pendingSource: SourceLanguage? = null): String =
    languageRowLabel(resources(), source, target, pendingSource)

/** The resources, read again when the configuration (and so the language) changes, as [stringResource] does. */
@Composable
@ReadOnlyComposable
private fun resources(): Resources {
    LocalConfiguration.current
    return LocalContext.current.resources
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
    PaperSheet(stringResource(R.string.settings_language), onDismiss, expand = true) {
        SectionLabel(stringResource(R.string.settings_language_read_from), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        SourceLanguage.entries.forEach { language ->
            val reason = sourceUnavailable(language)
            PaperSheetRow(stringResource(language.label), reason, language == source, enabled = reason == null) {
                onChooseSource(language)
            }
        }
        Divider(Modifier.padding(horizontal = 16.dp))
        SectionLabel(stringResource(R.string.settings_language_translate_into), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        TargetLanguage.entries.forEach { language ->
            val reason = targetUnavailable(language)
            PaperSheetRow(stringResource(language.label), reason, language == target, enabled = reason == null) {
                onChooseTarget(language)
            }
        }
    }
}

/** Every surface that chooses a target language asks the same thing when the model in use writes English only (#338). */
@Composable
internal fun LanguageOfferDialog(offer: LanguageSwitch.Offer, keep: TargetLanguage, onAccept: () -> Unit, onDecline: () -> Unit) {
    val language = stringResource(offer.language.inlineLabel)
    val body = if (offer.downloadBytes > 0) {
        stringResource(R.string.settings_offer_target_download, offer.current.name, offer.model.name, language, offer.downloadBytes.toFileSizeString())
    } else {
        stringResource(R.string.settings_offer_target, offer.current.name, offer.model.name, language)
    }
    PaperDialog(
        title = stringResource(R.string.settings_offer_switch_title, offer.model.name),
        onDismissRequest = onDecline,
        confirm = DialogAction(stringResource(R.string.settings_offer_switch), onClick = onAccept),
        dismiss = listOf(DialogAction(stringResource(R.string.settings_offer_keep, stringResource(keep.inlineLabel)), onClick = onDecline))
    ) { Text(body) }
}

/** What the source-language offer dialog explains for an LLM switch, an on-demand OCR pack, or both (ADR-0027). */
internal fun sourceLanguageOfferText(resources: Resources, offer: LanguageSwitch.SourceOffer): String {
    val lang = resources.getString(offer.language.inlineLabel)
    val current = offer.current
    val model = offer.model
    val size = offer.downloadBytes.toFileSizeString()
    if (current == null || model == null) return resources.getString(R.string.settings_offer_source_needs_reader, lang, size)
    val text = when {
        offer.downloadsOcr && offer.llmDownloadBytes > 0 -> R.string.settings_offer_source_switch_and_reader
        offer.downloadsOcr -> R.string.settings_offer_source_reader_only
        offer.downloadBytes > 0 -> R.string.settings_offer_source_switch_download
        else -> R.string.settings_offer_source_switch_on_phone
    }
    return resources.getString(text, current.name, lang, model.name, size)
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
    val lang = stringResource(offer.language.inlineLabel)
    val model = offer.model
    val title = when {
        offer.switchesModel && offer.downloadsOcr -> stringResource(R.string.settings_offer_read_title, lang)
        model != null -> stringResource(R.string.settings_offer_switch_title, model.name)
        else -> stringResource(R.string.settings_offer_reader_title, lang)
    }
    val confirmLabel = when {
        offer.switchesModel && offer.downloadsOcr -> stringResource(R.string.settings_offer_switch_and_download)
        offer.switchesModel -> stringResource(R.string.settings_offer_switch)
        else -> stringResource(R.string.settings_offer_download)
    }
    PaperDialog(
        title = title,
        onDismissRequest = onDecline,
        confirm = DialogAction(confirmLabel, onClick = onAccept),
        dismiss = listOf(DialogAction(stringResource(R.string.settings_offer_keep, stringResource(keep.inlineLabel)), onClick = onDecline))
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(sourceLanguageOfferText(resources(), offer))
            if (onMeteredNetwork && offer.downloadBytes > 0) StepWarning(DATA_LIMIT_WARNING)
        }
    }
}
