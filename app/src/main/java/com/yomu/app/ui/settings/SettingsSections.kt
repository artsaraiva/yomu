package com.yomu.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.ModelManager
import com.yomu.app.ui.theme.*

/** One on/off setting on its own surface; the whole row toggles it. */
@Composable
internal fun SwitchPanel(title: String, description: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    PaperSurface(Modifier.fillMaxWidth()) { SwitchRow(title, description, enabled, onChange) }
}

/** One on/off setting inside a surface the caller supplies; the whole row toggles it. */
@Composable
internal fun SwitchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        PaperSwitch(checked)
    }
}

/** One reading slot's picker row; the caller supplies the surface it sits on. The translation models have the Translator page (#548). */
@Composable
internal fun ModelSlot(state: SettingsUiState, viewModel: SettingsViewModel, type: ModelType, title: String, description: String) {
    // On-demand language OCR packs follow SourceLanguage automatically, with no separate picker or delete UI (ADR-0027).
    val deliverables = state.deliverables[type].orEmpty().let { list ->
        if (type == ModelType.OCR) list.filter { it.id == ModelManager.SLOT_DEFAULTS.getValue(ModelType.OCR) } else list
    }
    val resources = LocalContext.current.resources
    SlotPicker(
        title = title,
        description = description,
        deliverables = deliverables,
        selectedId = state.selectedIds[type],
        pendingId = state.pendingIds[type],
        statuses = state.models.associate { it.id to it.status },
        downloads = state.downloads,
        fitGrade = state::fitGrade,
        switchReasons = state::switchReasons,
        languageBlock = { state.languageBlock(resources, it) },
        phoneModelIdle = false,
        onPick = { viewModel.pickModel(type, it) },
        onCancel = viewModel::cancelDownload,
        onDelete = viewModel::deleteModel
    )
}
