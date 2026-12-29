package com.yomu.app.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yomu.app.R
import com.yomu.app.ui.navigation.GlossarySection
import com.yomu.app.ui.theme.DialogAction
import com.yomu.app.ui.theme.PaperButton
import com.yomu.app.ui.theme.PaperDialog
import com.yomu.app.ui.theme.PaperSurface
import com.yomu.app.ui.theme.PaperTextField
import com.yomu.core.SourceLanguage
import java.io.Serializable

/** Hint for entering source-language names, shown when [sourceLanguage] needs base stems without particles (ADR-0027). */
@StringRes
internal fun glossaryTermTip(sourceLanguage: SourceLanguage): Int? = when (sourceLanguage) {
    SourceLanguage.KOREAN -> R.string.settings_names_korean_tip
    SourceLanguage.JAPANESE, SourceLanguage.CHINESE -> null
}

/** The original term identifies the entry even when both fields change. Null means a new name. */
internal data class GlossaryDraft(val originalTerm: String?, val term: String, val rendering: String) : Serializable

/** Restores both the open dialog and its draft without writing an unfinished edit to the glossary. */
@Composable
internal fun rememberGlossaryEditor(): MutableState<GlossaryDraft?> = rememberSaveable { mutableStateOf(null) }

@Composable
fun NameGlossarySettings(
    viewModel: NameGlossaryViewModel,
    onBack: () -> Unit,
    sections: Set<GlossarySection> = emptySet()
) {
    val enabled by viewModel.enabled.collectAsState()
    val entries by viewModel.entries.collectAsState()
    val sourceLanguage by viewModel.sourceLanguage.collectAsState()
    var editing by rememberGlossaryEditor()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    SettingsPage(stringResource(SettingsSection.NameGlossary.title), stringResource(SettingsSection.NameGlossary.description), onBack) {
        SwitchPanel(stringResource(R.string.settings_names_use_title), stringResource(R.string.settings_names_use_description), enabled, viewModel::setEnabled)
        sections.forEach { it.content(viewModel::refresh) }
        PaperButton(stringResource(R.string.settings_names_add), { editing = GlossaryDraft(null, "", "") })
        glossaryTermTip(sourceLanguage)?.let { tip ->
            Text(stringResource(tip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PaperSurface(Modifier.fillMaxWidth()) {
            Column {
                if (entries.isEmpty()) {
                    Text(
                        stringResource(R.string.settings_names_empty),
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                entries.forEach { entry ->
                    Surface(onClick = { editing = GlossaryDraft(entry.term, entry.term, entry.rendering) }, color = Color.Transparent) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(entry.rendering, style = MaterialTheme.typography.titleMedium)
                            Text(entry.term, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    editing?.let { draft ->
        GlossaryEntryDialog(
            draft = draft,
            sourceLanguage = sourceLanguage,
            onEdit = { editing = it },
            onSave = { if (viewModel.save(draft.term, draft.rendering, draft.originalTerm)) editing = null },
            onDelete = draft.originalTerm?.let { original -> { viewModel.delete(original); editing = null } },
            onDismiss = { editing = null }
        )
    }
}

/** Adds a name when [onDelete] is null, and edits the original entry otherwise. */
@Composable
private fun GlossaryEntryDialog(
    draft: GlossaryDraft,
    sourceLanguage: SourceLanguage,
    onEdit: (GlossaryDraft) -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    PaperDialog(
        title = stringResource(if (onDelete == null) R.string.settings_names_add else R.string.settings_names_edit),
        onDismissRequest = onDismiss,
        confirm = DialogAction(stringResource(R.string.settings_save), enabled = draft.term.isNotBlank() && draft.rendering.isNotBlank(), onClick = onSave),
        dismiss = listOfNotNull(
            onDelete?.let { DialogAction(stringResource(R.string.settings_delete), onClick = it) },
            DialogAction(stringResource(R.string.settings_cancel), onClick = onDismiss)
        )
    ) {
        GlossaryEntryFields(
            draft.term, { onEdit(draft.copy(term = it)) },
            draft.rendering, { onEdit(draft.copy(rendering = it)) },
            sourceLanguage
        )
    }
}

@Composable
internal fun GlossaryEntryFields(
    term: String,
    onTermChange: (String) -> Unit,
    rendering: String,
    onRenderingChange: (String) -> Unit,
    sourceLanguage: SourceLanguage
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val tip = glossaryTermTip(sourceLanguage)?.let { stringResource(it) }
        PaperTextField(term, onTermChange, stringResource(R.string.settings_names_original_term), supportingText = tip)
        PaperTextField(rendering, onRenderingChange, stringResource(R.string.settings_names_rendering))
    }
}
