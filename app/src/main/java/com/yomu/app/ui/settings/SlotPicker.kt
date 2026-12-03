package com.yomu.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.service.LanguageSwitch
import com.yomu.app.service.Recommendation
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.service.SwitchReason
import com.yomu.app.translation.FitGrade
import com.yomu.app.ui.theme.*
import com.yomu.core.TargetLanguage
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
                    Text(deliverables.firstOrNull { it.id == selectedId }?.name ?: "No model selected", style = MaterialTheme.typography.titleSmall)
                    deliverables.firstOrNull { it.id == pendingId }?.let {
                        Text("Switches to ${it.name} when its download finishes", style = MaterialTheme.typography.bodySmall, color = muted)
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
 * The slot's model list, opened from [SlotPicker]'s card or from setup's Change link (#464), in the order given. Given
 * a [recommendation], the translator's sheet badges the recommended model under "Use recommended for this phone"
 * (#591); given [onShowAllModels], it ends with the "Show all models" switch (#593).
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            recommendation?.let { UseRecommended(it, onUseRecommended) }
            deliverables.forEach { deliverable ->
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
internal fun deleteSelectedPrompt(phoneModelIdle: Boolean): DeletePrompt = if (phoneModelIdle) {
    DeletePrompt(
        "Delete this model?",
        "It isn't translating now, so reading stays on. If the server stops being set up, its pages go to the " +
            "phone, and Yomu can't translate until you pick and download a model."
    )
} else {
    DeletePrompt("Delete the model in use?", "Yomu can't translate or read until you pick and download a model.")
}

/** Asked before a slot's selected model is deleted, wherever the delete starts; see [deleteSelectedPrompt]. */
@Composable
internal fun DeleteSelectedDialog(phoneModelIdle: Boolean, onDelete: () -> Unit, onKeep: () -> Unit) {
    val prompt = deleteSelectedPrompt(phoneModelIdle)
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text(prompt.title) },
        text = { Text(prompt.text) },
        confirmButton = { TextButton(onClick = onDelete) { Text("Delete") } },
        dismissButton = { TextButton(onClick = onKeep) { Text("Keep") } }
    )
}

/** What the "Before you switch" dialog says for [reason] (#590). */
internal fun switchReasonText(reason: SwitchReason): String = when (reason) {
    SwitchReason.SLOW -> "It takes longer to translate each page."
    SwitchReason.TIGHT -> "It needs most of this phone's memory. Yomu may close while translating."
}

/**
 * Every surface that picks a model asks the same thing before a switch to a Slow or Tight one, listing each of
 * [reasons] in one dialog so the reader is asked once. Cancelling keeps the current selection.
 */
@Composable
internal fun BeforeYouSwitchDialog(reasons: Set<SwitchReason>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Before you switch") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { reasons.forEach { Text(switchReasonText(it)) } }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Switch") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Every surface that chooses a language asks the same thing when the model in use writes English only (#338). */
@Composable
internal fun LanguageOfferDialog(offer: LanguageSwitch.Offer, keep: TargetLanguage, onAccept: () -> Unit, onDecline: () -> Unit) {
    val download = if (offer.downloadBytes > 0) " It downloads ${offer.downloadBytes.toFileSizeString()} first." else ""
    AlertDialog(
        onDismissRequest = onDecline,
        title = { Text("Switch to ${offer.model.name}?") },
        text = { Text("${offer.current.name} writes English only. ${offer.model.name} can translate into ${offer.language.promptName}.$download") },
        confirmButton = { TextButton(onClick = onAccept) { Text("Switch") } },
        dismissButton = { TextButton(onClick = onDecline) { Text("Keep ${keep.promptName}") } }
    )
}

internal fun deliverableStatus(status: ModelStatus?, progress: Int?, selected: Boolean, pending: Boolean): String = when {
    progress != null -> "Downloading $progress%"
    status == ModelStatus.READY -> if (selected) "In use" else "Downloaded"
    status == ModelStatus.ERROR -> "Couldn't download"
    else -> "Not downloaded"
} + if (pending) " · Takes over when downloaded" else ""

/** A Tight model's label, which every surface draws in the error color (#590). */
internal const val TIGHT_FIT_LABEL = "Tight fit: may close Yomu"

/** What a row says about a model's fit where space is short: nothing for a Comfortable one (#590). */
internal fun fitWarning(grade: FitGrade): String? = when (grade) {
    FitGrade.COMFORTABLE -> null
    FitGrade.TIGHT -> TIGHT_FIT_LABEL
    FitGrade.WONT_FIT -> "Needs more memory"
}

internal fun deliverableDetail(deliverable: SlotDeliverable, grade: FitGrade, languageBlock: String? = null): String = listOfNotNull(
    deliverable.sizeBytes.toFileSizeString(),
    deliverable.speed.label,
    deliverable.languageLabel.takeIf { languageBlock == null },
    deliverable.licence,
    "Experimental".takeIf { deliverable.experimental },
    fitWarning(grade) ?: "Fits this phone",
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
    val statusLabel = deliverableStatus(status, progress, selected, pending)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = onPick, enabled = pickable)
            Column(Modifier.weight(1f)) {
                if (recommended) RecommendedBadge()
                Text(deliverable.name, style = MaterialTheme.typography.titleSmall, color = if (pickable) LocalContentColor.current else muted)
                Text(warnedText(deliverableDetail(deliverable, grade, languageBlock), TIGHT_FIT_LABEL), style = MaterialTheme.typography.bodySmall, color = muted)
                Text(
                    statusLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status == ModelStatus.ERROR && progress == null) MaterialTheme.colorScheme.error else muted
                )
            }
            when {
                progress != null -> PaperButton("Cancel", onCancel)
                status == ModelStatus.READY -> PaperButton("Delete", onDelete)
                else -> PaperButton(if (status == ModelStatus.ERROR) "Retry" else "Download", onPick, enabled = pickable)
            }
        }
        progress?.let {
            LinearProgressIndicator(progress = it / 100f, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}
