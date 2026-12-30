package com.yomu.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.translation.FitGrade
import com.yomu.app.ui.theme.PaperButton
import com.yomu.app.ui.theme.PaperSheet
import com.yomu.app.ui.theme.PaperSurface
import com.yomu.app.ui.theme.warnedText

/**
 * The phone's side of the Translator page (#548). Each group keeps downloaded models selectable, with the
 * rest offered to download. A single fold holds the ones that need more memory. "Show all models" (#593)
 * expands the shortlist and a model's detail offers its licence, experimental status and Delete.
 */
@Composable
internal fun PhoneModelList(
    state: SettingsUiState,
    onPick: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDelete: (String) -> Unit,
    onUseRecommended: () -> Unit,
    onShowAllModels: (Boolean) -> Unit
) {
    val deliverables = state.listedModels()
    val statuses = state.models.associate { it.id to it.status }
    val selectedId = state.selectedIds[ModelType.LLM]
    val pendingId = state.pendingIds[ModelType.LLM]
    val groups = phoneModels(deliverables, statuses, state.downloads.keys + setOfNotNull(pendingId), state::fits)
    var showTooBig by rememberSaveable { mutableStateOf(false) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmSwitch by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf<String?>(null) }
    val pick: (SlotDeliverable) -> Unit = { if (state.switchReasons(it).isNotEmpty()) confirmSwitch = it.id else onPick(it.id) }
    val resources = LocalContext.current.resources

    UseRecommended(state.recommendation, onUseRecommended, Modifier.fillMaxWidth())
    TranslatorGroups(groups.downloaded + groups.toDownload) { model ->
        val status = statuses[model.id]
        val recommended = model.id == state.recommendation.id
        val block = state.languageBlock(resources, model)
        val grade = state.fitGrade(model)
        val pickable = state.fits(model) && block == null
        if (status == ModelStatus.READY) {
            val inUse = state.phoneTranslates && model.id == selectedId
            DownloadedCard(
                model, recommended, inUse, pickable, downloadedLine(resources, model, inUse, block, grade),
                onPick = { pick(model) }, onMore = { detailId = model.id }
            )
        } else {
            val progress = state.downloads[model.id]
            PaperSurface(Modifier.fillMaxWidth()) {
                DownloadRow(
                    model, recommended, status, progress, pickable,
                    downloadNote(resources, status, progress, model.id == pendingId, block, grade),
                    onPick = { pick(model) }, onCancel = { onCancel(model.id) }, onMore = { detailId = model.id }
                )
            }
        }
    }
    if (groups.tooBig.isNotEmpty()) {
        TooBigCard(groups.tooBig, showTooBig, onToggle = { showTooBig = !showTooBig }) { detailId = it.id }
    }
    ShowAllModels(state.showAllModels, onShowAllModels)

    deliverables.firstOrNull { it.id == detailId }?.let { model ->
        ModelDetailSheet(
            model, state.fitGrade(model), downloaded = statuses[model.id] == ModelStatus.READY,
            onDelete = {
                detailId = null
                if (model.id == selectedId) confirmDelete = model.id else onDelete(model.id)
            },
            onDismiss = { detailId = null }
        )
    }
    confirmDelete?.let { id ->
        DeleteSelectedDialog(
            phoneModelIdle = !state.phoneTranslates,
            onDelete = {
                confirmDelete = null
                onDelete(id)
            },
            onKeep = { confirmDelete = null }
        )
    }
    deliverables.firstOrNull { it.id == confirmSwitch }?.let { model ->
        BeforeYouSwitchDialog(
            state.switchReasons(model),
            onConfirm = {
                confirmSwitch = null
                onPick(model.id)
            },
            onDismiss = { confirmSwitch = null }
        )
    }
}

/** What left the model's card: its size, licence, experimental status and fit, and Delete once it is downloaded. */
@Composable
private fun ModelDetailSheet(model: SlotDeliverable, grade: FitGrade, downloaded: Boolean, onDelete: () -> Unit, onDismiss: () -> Unit) {
    PaperSheet(model.name, onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ModelTags(model)
            val resources = LocalContext.current.resources
            modelFacts(resources, model, grade).forEach { Text(warnedText(it, tightFitLabel(resources)), style = MaterialTheme.typography.bodyMedium) }
            if (downloaded) PaperButton(stringResource(R.string.translator_delete), onDelete)
        }
    }
}
