package com.yomu.app.ui.home

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.AppDestination
import com.yomu.app.ui.label
import com.yomu.app.ui.settings.SlotPickerSheet
import com.yomu.app.ui.settings.languageLabel
import com.yomu.app.ui.theme.*
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage

/**
 * First-run setup as one stepper (#547): the language, the reading kit, then permission to draw over other apps. The
 * step whose turn it is opens in place with its next action in the accent (#630); once all three are done that action
 * starts reading.
 */
@Composable
fun SetupScreen(state: HomeUiState, viewModel: HomeViewModel, onStartReading: () -> Unit, onOpenDestination: (AppDestination) -> Unit) {
    val context = LocalContext.current
    val phases = state.setupPhases()
    val allDone = phases.values.all { it == SetupPhase.Done }
    val textColors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    var changingTranslator by rememberSaveable { mutableStateOf(false) }
    // The kit's own live region goes when its step collapses, so the end of the download is announced from here.
    val view = LocalView.current
    val kitDone = phases.getValue(SetupStepId.Kit) == SetupPhase.Done
    var wasRunning by remember { mutableStateOf(false) }
    val kitDownloaded = stringResource(R.string.setup_kit_announce_downloaded)
    val permissionTitle = stringResource(R.string.setup_permission_title)
    LaunchedEffect(state.setupRunning, kitDone) {
        if (wasRunning && kitDone) view.announceForAccessibility(kitDownloaded)
        wasRunning = state.setupRunning
    }
    // The server's setup and Settings change which translator takes the pages, and with it whether the phone model is needed.
    LaunchedEffect(Unit) { viewModel.refreshSlots() }
    state.translatorConfirm?.let {
        TranslatorConfirmDialog(it.confirm, { viewModel.acceptTranslatorConfirm()?.let(onOpenDestination) }, viewModel::declineTranslatorConfirm)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            YomuMark(48.dp)
            Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
            Text(stringResource(if (state.setupSkipsPhoneModel) R.string.setup_three_steps else R.string.setup_three_steps_on_phone))
        }
        when (phases.getValue(SetupStepId.Language)) {
            SetupPhase.Done -> DoneStep(stringResource(R.string.setup_language), languageLabel(state.setupSourceLanguage, state.setupLanguage)) {
                // Not mid-download: another language can swap the translator being fetched.
                if (!state.setupRunning) {
                    val changeLanguage = stringResource(R.string.setup_change_language)
                    TextButton(colors = textColors, onClick = viewModel::reopenSetupLanguage, modifier = Modifier.semantics { contentDescription = changeLanguage }) { Text(stringResource(R.string.setup_change)) }
                }
            }
            else -> LanguageStep(state, viewModel::chooseSetupSourceLanguage, viewModel::chooseSetupLanguage, viewModel::confirmSetupLanguage)
        }
        when (phases.getValue(SetupStepId.Kit)) {
            SetupPhase.Done -> DoneStep(stringResource(R.string.setup_reading_kit), state.setupKit().progressText(context.resources))
            SetupPhase.Active -> KitStep(
                state, viewModel::prepareSetup, { changingTranslator = true }, viewModel::setupWith,
                { group, entry -> viewModel.pickTranslatorEntry(group, entry)?.let(onOpenDestination) },
                viewModel::setConnection, viewModel::continueKitOnMeteredData
            )
            SetupPhase.Later -> LaterStep(2, stringResource(KIT_TITLE), stringResource(KIT_CAPTION))
        }
        when (phases.getValue(SetupStepId.Permission)) {
            SetupPhase.Done -> DoneStep(stringResource(R.string.setup_permission_done), stringResource(R.string.setup_permission_allowed))
            SetupPhase.Active -> ActiveStep(3, permissionTitle, stringResource(R.string.setup_permission_caption)) {
                PrimaryStepAction(stringResource(R.string.setup_open_android_settings), {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                })
            }
            SetupPhase.Later -> LaterStep(3, permissionTitle, stringResource(R.string.setup_permission_later_caption))
        }
        if (allDone) {
            PrimaryStepAction(stringResource(R.string.home_start_reading), { if (viewModel.completeSetup()) onStartReading() }, icon = Icons.Default.PlayArrow)
            Text(
                stringResource(R.string.setup_share_screen_note),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            // With every step done there is nothing to finish later, so the quiet way out completes setup too.
            if (allDone) TextButton(colors = textColors, onClick = { viewModel.completeSetup() }) { Text(stringResource(R.string.setup_go_home)) }
            else TextButton(colors = textColors, onClick = viewModel::dismissSetup) { Text(stringResource(R.string.setup_finish_later)) }
        }
    }
    if (changingTranslator) {
        SlotPickerSheet(
            title = stringResource(R.string.home_choice_translator),
            deliverables = state.listedModels(),
            selectedId = state.chosenIds[ModelType.LLM],
            pendingId = null,
            statuses = state.models.associate { it.id to it.status },
            downloads = emptyMap(),
            fitGrade = state::fitGrade,
            switchReasons = state::switchReasons,
            languageBlock = { state.setupLanguageBlock(context.resources, it) },
            phoneModelIdle = !state.phoneTranslates,
            onPick = {
                viewModel.pickSetupModel(ModelType.LLM, it)
                changingTranslator = false
            },
            onCancel = {},
            onDelete = viewModel::deleteModel,
            onDismiss = { changingTranslator = false },
            recommendation = state.recommendation,
            onUseRecommended = {
                viewModel.useRecommended()
                changingTranslator = false
            },
            showAllModels = state.showAllModels,
            onShowAllModels = viewModel::setShowAllModels
        )
    }
}

/** Setup's open first step: the languages come before the download because they decide which translator the kit carries. */
@Composable
internal fun LanguageStep(
    state: HomeUiState,
    onChooseSource: (SourceLanguage) -> Unit,
    onChooseTarget: (TargetLanguage) -> Unit,
    onConfirm: () -> Unit
) {
    val resources = LocalContext.current.resources
    ActiveStep(1, stringResource(R.string.setup_language)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel(stringResource(R.string.setup_read_from))
            Column(Modifier.selectableGroup()) {
                SourceLanguage.entries.forEach { language ->
                    LanguageOptionRow(
                        label = stringResource(language.label),
                        reason = state.sourceLanguageUnavailable(resources, language),
                        selected = language == state.setupSourceLanguage,
                        onClick = { onChooseSource(language) }
                    )
                }
            }
            Divider()
            SectionLabel(stringResource(R.string.setup_translate_into))
            val targets = TargetLanguage.entries
            val reasons = targets.associateWith { state.languageUnavailable(resources, it) }
            BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
                // Leave room for a radio and a two-word language. Explanations always get a full row.
                val pair = maxWidth >= 304.dp * LocalDensity.current.fontScale && reasons.values.all { it == null }
                Column {
                    targets.chunked(if (pair) 2 else 1).forEach { line ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            line.forEach { language ->
                                LanguageOptionRow(
                                    label = stringResource(language.label),
                                    reason = reasons[language],
                                    selected = language == state.setupLanguage,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onChooseTarget(language) }
                                )
                            }
                        }
                    }
                }
            }
        }
        PrimaryStepAction(stringResource(R.string.setup_continue), onConfirm)
    }
}

@Composable
private fun LanguageOptionRow(label: String, reason: String?, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.fillMaxWidth().selectable(selected, enabled = reason == null, role = Role.RadioButton, onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PaperRadio(selected, enabled = reason == null)
        Column {
            Text(label, style = MaterialTheme.typography.titleSmall, color = if (reason == null) LocalContentColor.current else muted)
            reason?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
        }
    }
}
