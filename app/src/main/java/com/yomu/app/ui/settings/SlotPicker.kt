package com.yomu.app.ui.settings

import android.content.res.Resources
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.service.Recommendation
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.service.SwitchReason
import com.yomu.app.translation.FitGrade
import com.yomu.app.ui.theme.*
import com.yomu.core.toFileSizeString

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SlotPicker(
    title: String,
    description: String,
    deliverables: List<SlotDeliverable>,
    selectedId: String?,
    pendingId: String?,
    statuses: Map<String, ModelStatus>,
    downloads: Map<String, Int>,
    fitGrade: (SlotDeliverable) -> FitGrade,
    switchReasons: (SlotDeliverable) -> Set<SwitchReason>,
    languageBlock: (SlotDeliverable) -> String?,
    phoneModelIdle: Boolean,
    onPick: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SettingRow(title, description) {
        Surface(onClick = { open = true }, color = Color.Transparent, shape = MaterialTheme.shapes.medium) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        deliverables.firstOrNull { it.id == selectedId }?.name ?: stringResource(R.string.translator_no_model_selected),
                        style = MaterialTheme.typography.titleSmall
                    )
                    deliverables.firstOrNull { it.id == pendingId }?.let {
                        Text(stringResource(R.string.translator_switches_when_downloaded, it.name), style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                }
                Icon(Icons.Default.KeyboardArrowRight, contentDescription = null)
            }
        }
    }
    if (open) SlotPickerSheet(
        title, deliverables, selectedId, pendingId, statuses, downloads, fitGrade, switchReasons, languageBlock, phoneModelIdle,
        onPick, onCancel, onDelete, onDismiss = { open = false }
    )
}

/**
 * The slot's model list, opened from [SlotPicker]'s card or from setup's Change link (#464), with translator groups. Given
 * a [recommendation], the translator's sheet badges the recommended model under "Use recommended for this phone"
 * (#591); given [onShowAllModels], it ends with the "Show all models" switch (#593).
 */
@Composable
internal fun SlotPickerSheet(
    title: String,
    deliverables: List<SlotDeliverable>,
    selectedId: String?,
    pendingId: String?,
    statuses: Map<String, ModelStatus>,
    downloads: Map<String, Int>,
    fitGrade: (SlotDeliverable) -> FitGrade,
    switchReasons: (SlotDeliverable) -> Set<SwitchReason>,
    languageBlock: (SlotDeliverable) -> String?,
    phoneModelIdle: Boolean,
    onPick: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
    recommendation: Recommendation? = null,
    onUseRecommended: () -> Unit = {},
    showAllModels: Boolean = false,
    onShowAllModels: ((Boolean) -> Unit)? = null
) {
    var confirmDelete by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmSwitch by rememberSaveable { mutableStateOf<String?>(null) }
    PaperSheet(title, onDismiss) {
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            recommendation?.let { UseRecommended(it, onUseRecommended) }
            val row: @Composable (SlotDeliverable) -> Unit = { deliverable ->
                DeliverableRow(
                    deliverable = deliverable,
                    recommended = deliverable.id == recommendation?.id,
                    selected = deliverable.id == selectedId,
                    pending = deliverable.id == pendingId,
                    status = statuses[deliverable.id],
                    progress = downloads[deliverable.id],
                    grade = fitGrade(deliverable),
                    languageBlock = languageBlock(deliverable),
                    onPick = { if (switchReasons(deliverable).isNotEmpty()) confirmSwitch = deliverable.id else onPick(deliverable.id) },
                    onCancel = { onCancel(deliverable.id) },
                    onDelete = { if (deliverable.id == selectedId) confirmDelete = deliverable.id else onDelete(deliverable.id) }
                )
            }
            if (recommendation == null) deliverables.forEach { row(it) } else TranslatorGroups(deliverables, row = row)
            onShowAllModels?.let { ShowAllModels(showAllModels, it) }
        }
    }
    confirmDelete?.let { id ->
        DeleteSelectedDialog(
            phoneModelIdle,
            onDelete = {
                confirmDelete = null
                onDelete(id)
            },
            onKeep = { confirmDelete = null }
        )
    }
    deliverables.firstOrNull { it.id == confirmSwitch }?.let { deliverable ->
        BeforeYouSwitchDialog(
            switchReasons(deliverable),
            onConfirm = {
                confirmSwitch = null
                onPick(deliverable.id)
            },
            onDismiss = { confirmSwitch = null }
        )
    }
}

internal data class DeletePrompt(val title: String, val text: String)

/**
 * What deleting a slot's selected model asks. While [phoneModelIdle], another translator takes the pages and the
 * slot's model is only its fallback, so reading stays on without it (#536).
 */
internal fun deleteSelectedPrompt(resources: Resources, phoneModelIdle: Boolean): DeletePrompt = if (phoneModelIdle) {
    DeletePrompt(resources.getString(R.string.translator_delete_idle_title), resources.getString(R.string.translator_delete_idle_text))
} else {
    DeletePrompt(resources.getString(R.string.translator_delete_in_use_title), resources.getString(R.string.translator_delete_in_use_text))
}

/** Asked before a slot's selected model is deleted, wherever the delete starts; see [deleteSelectedPrompt]. */
@Composable
internal fun DeleteSelectedDialog(phoneModelIdle: Boolean, onDelete: () -> Unit, onKeep: () -> Unit) {
    val prompt = deleteSelectedPrompt(LocalContext.current.resources, phoneModelIdle)
    PaperDialog(
        title = prompt.title,
        onDismissRequest = onKeep,
        confirm = DialogAction(stringResource(R.string.translator_delete), onClick = onDelete),
        dismiss = listOf(DialogAction(stringResource(R.string.translator_keep), onClick = onKeep))
    ) { Text(prompt.text) }
}

/** What the "Before you switch" dialog says for [reason] (#590). */
internal fun switchReasonText(resources: Resources, reason: SwitchReason): String = resources.getString(
    when (reason) {
        SwitchReason.SLOW -> R.string.translator_switch_reason_slow
        SwitchReason.TIGHT -> R.string.translator_switch_reason_tight
    }
)

/**
 * Every surface that picks a model asks the same thing before a switch to a Slow or Tight one, listing each of
 * [reasons] in one dialog so the reader is asked once. Cancelling keeps the current selection.
 */
@Composable
internal fun BeforeYouSwitchDialog(reasons: Set<SwitchReason>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val resources = LocalContext.current.resources
    PaperDialog(
        title = stringResource(R.string.translator_switch_title),
        onDismissRequest = onDismiss,
        confirm = DialogAction(stringResource(R.string.translator_switch_confirm), onClick = onConfirm),
        dismiss = listOf(DialogAction(stringResource(R.string.translator_cancel), onClick = onDismiss))
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { reasons.forEach { Text(switchReasonText(resources, it)) } }
    }
}

internal fun deliverableStatus(resources: Resources, status: ModelStatus?, progress: Int?, selected: Boolean, pending: Boolean): String {
    val state = when {
        progress != null -> resources.getString(R.string.translator_status_downloading, progress)
        status == ModelStatus.READY -> resources.getString(if (selected) R.string.translator_status_in_use else R.string.translator_status_downloaded)
        status == ModelStatus.ERROR -> resources.getString(R.string.translator_status_failed)
        else -> resources.getString(R.string.translator_status_not_downloaded)
    }
    return if (pending) resources.getString(R.string.translator_status_pending, state) else state
}

/** A Tight model's label, which every surface draws in the error color (#590). */
internal fun tightFitLabel(resources: Resources): String = resources.getString(R.string.translator_fit_tight)

/** What a row says about a model's fit where space is short: nothing for a Comfortable one (#590). */
internal fun fitWarning(resources: Resources, grade: FitGrade): String? = when (grade) {
    FitGrade.COMFORTABLE -> null
    FitGrade.TIGHT -> tightFitLabel(resources)
    FitGrade.WONT_FIT -> resources.getString(R.string.translator_fit_wont_fit)
}

internal fun deliverableDetail(resources: Resources, deliverable: SlotDeliverable, grade: FitGrade, languageBlock: String? = null): String = listOfNotNull(
    deliverable.sizeBytes.toFileSizeString(),
    resources.getString(deliverable.speed.label),
    deliverable.languageLabel(resources).takeIf { languageBlock == null },
    deliverable.licence,
    resources.getString(R.string.translator_experimental).takeIf { deliverable.experimental },
    fitWarning(resources, grade) ?: resources.getString(R.string.translator_fit_comfortable),
    languageBlock
).joinToString(" · ")

@Composable
private fun DeliverableRow(
    deliverable: SlotDeliverable,
    recommended: Boolean,
    selected: Boolean,
    pending: Boolean,
    status: ModelStatus?,
    progress: Int?,
    grade: FitGrade,
    languageBlock: String?,
    onPick: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    val pickable = grade != FitGrade.WONT_FIT && languageBlock == null
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val resources = LocalContext.current.resources
    val statusLabel = deliverableStatus(resources, status, progress, selected, pending)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PaperRadio(selected = selected, onClick = onPick, enabled = pickable)
            Column(Modifier.weight(1f)) {
                if (recommended) RecommendedBadge()
                Text(deliverable.name, style = MaterialTheme.typography.titleSmall, color = if (pickable) LocalContentColor.current else muted)
                Text(warnedText(deliverableDetail(resources, deliverable, grade, languageBlock), tightFitLabel(resources)), style = MaterialTheme.typography.bodySmall, color = muted)
                Text(
                    statusLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status == ModelStatus.ERROR && progress == null) MaterialTheme.colorScheme.error else muted
                )
            }
            when {
                progress != null -> PaperButton(stringResource(R.string.translator_cancel), onCancel)
                status == ModelStatus.READY -> PaperButton(stringResource(R.string.translator_delete), onDelete)
                else -> PaperButton(
                    stringResource(if (status == ModelStatus.ERROR) R.string.translator_retry else R.string.translator_download), onPick, enabled = pickable
                )
            }
        }
        progress?.let {
            LinearProgressIndicator(progress = it / 100f, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}
