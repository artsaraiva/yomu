package com.yomu.app.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.PickerGroup
import com.yomu.app.translation.FitGrade
import com.yomu.app.translation.TranslatorPickerEntry
import com.yomu.app.ui.settings.BeforeYouSwitchDialog
import com.yomu.app.ui.settings.LanguageSheet
import com.yomu.app.ui.settings.SettingsSection
import com.yomu.app.ui.settings.TranslatorGroups
import com.yomu.app.ui.settings.deliverableStatus
import com.yomu.app.ui.settings.fitWarning
import com.yomu.app.ui.settings.tightFitLabel
import com.yomu.app.ui.settings.languageRowLabel
import com.yomu.app.ui.theme.PaperSheet
import com.yomu.app.ui.theme.PaperSheetRow
import com.yomu.app.ui.theme.PaperSurface
import com.yomu.app.ui.theme.SectionLabel
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.core.toFileSizeString

private enum class Choice { Language, Translator }

/**
 * The Language row and the Translator row, each opening a sheet. The translator sheet lists the phone's models, then
 * a group for each registered translator that offers entries (#534), and the checked row is the one that translates
 * the next page (ADR-0023). The phone's group holds only the models on the phone; the rest of the catalog is in
 * Settings › Translator.
 */
@Composable
internal fun ReadingChoices(
    state: HomeUiState,
    onPickTranslationModel: (String) -> Unit,
    onPickTranslatorEntry: (PickerGroup, TranslatorPickerEntry) -> Unit,
    onOpenSettings: (SettingsSection) -> Unit,
    onChooseSourceLanguage: (SourceLanguage) -> Unit,
    onChooseLanguage: (TargetLanguage) -> Unit
) {
    var open by rememberSaveable { mutableStateOf<Choice?>(null) }
    var confirmSwitch by rememberSaveable { mutableStateOf<String?>(null) }
    val close = { open = null }
    val resources = LocalContext.current.resources
    PaperSurface(Modifier.fillMaxWidth()) {
        Column {
            ChoiceRow(Globe, stringResource(R.string.home_choice_language), languageRowLabel(state.sourceLanguage, state.targetLanguage, state.setupSourceLanguage)) { open = Choice.Language }
            Divider(Modifier.padding(horizontal = 16.dp))
            ChoiceRow(PhoneOutline, stringResource(R.string.home_choice_translator), state.translatorRowLabel(resources)) { open = Choice.Translator }
        }
    }
    when (open) {
        Choice.Language -> LanguageSheet(
            source = state.sourceLanguage,
            target = state.targetLanguage,
            sourceUnavailable = { state.sourceLanguageUnavailable(resources, it) },
            targetUnavailable = { state.languageUnavailable(resources, it) },
            onChooseSource = onChooseSourceLanguage,
            onChooseTarget = onChooseLanguage,
            onDismiss = close,
            offerOpen = state.languageOffer != null || state.sourceLanguageOffer != null
        )
        Choice.Translator -> PaperSheet(stringResource(R.string.home_choice_translator), close) {
            TranslatorRows(
                state,
                onPickModel = { id, asks ->
                    close()
                    if (asks) confirmSwitch = id else onPickTranslationModel(id)
                },
                onPickEntry = { group, entry -> close(); onPickTranslatorEntry(group, entry) },
                onMoreModels = { close(); onOpenSettings(SettingsSection.Translator) }
            )
        }
        null -> Unit
    }
    state.deliverables[ModelType.LLM].orEmpty().firstOrNull { it.id == confirmSwitch }?.let { deliverable ->
        BeforeYouSwitchDialog(
            state.switchReasons(deliverable),
            onConfirm = {
                confirmSwitch = null
                onPickTranslationModel(deliverable.id)
            },
            onDismiss = { confirmSwitch = null }
        )
    }
}

@Composable
private fun TranslatorRows(
    state: HomeUiState,
    onPickModel: (id: String, asks: Boolean) -> Unit,
    onPickEntry: (PickerGroup, TranslatorPickerEntry) -> Unit,
    onMoreModels: () -> Unit
) {
    val statuses = state.models.associate { it.id to it.status }
    val resources = LocalContext.current.resources
    SectionLabel(stringResource(R.string.home_on_this_phone), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    TranslatorGroups(state.phoneRows(), showHeadings = false) { deliverable ->
        val selected = state.checked(deliverable)
        val grade = state.fitGrade(deliverable)
        val languageBlock = state.languageBlock(resources, deliverable)
        val detail = listOfNotNull(
            deliverableStatus(resources, statuses[deliverable.id], null, selected, deliverable.id == state.translationPendingId),
            deliverable.sizeBytes.toFileSizeString(),
            resources.getString(deliverable.speed.label),
            // A blocked model says why instead; "English only" beside "Can't write French" says it twice.
            deliverable.languageLabel(resources).takeIf { languageBlock == null },
            fitWarning(resources, grade),
            languageBlock
        ).joinToString(" · ")
        PaperSheetRow(deliverable.name, detail, selected, enabled = grade != FitGrade.WONT_FIT && languageBlock == null, warning = tightFitLabel(resources)) {
            onPickModel(deliverable.id, state.switchReasons(deliverable).isNotEmpty())
        }
    }
    PaperSheetRow(stringResource(R.string.home_more_models), null, checked = false, onClick = onMoreModels)
    state.translatorGroups.forEach { group ->
        Divider(Modifier.padding(horizontal = 16.dp))
        SectionLabel(group.name, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        group.entries.forEach { entry -> PaperSheetRow(entry.name, entry.subtitle, entry.checked) { onPickEntry(group, entry) } }
    }
}

@Composable
private fun ChoiceRow(icon: ImageVector, label: String, value: String, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(onClick = onClick, color = Color.Transparent) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = muted)
                Text(value, style = MaterialTheme.typography.titleMedium)
            }
            Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = muted)
        }
    }
}
