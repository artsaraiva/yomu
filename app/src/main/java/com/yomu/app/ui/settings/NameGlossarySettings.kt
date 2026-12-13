package com.yomu.app.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.yomu.core.GlossaryEntry
import com.yomu.core.SourceLanguage

/** Hint for entering source-language names, shown when [sourceLanguage] needs base stems without particles (ADR-0027). */
@StringRes
internal fun glossaryTermTip(sourceLanguage: SourceLanguage): Int? = when (sourceLanguage) {
    SourceLanguage.KOREAN -> R.string.settings_names_korean_tip
    SourceLanguage.JAPANESE, SourceLanguage.CHINESE -> null
}

@Composable
fun NameGlossarySettings(
    viewModel: NameGlossaryViewModel,
    onBack: () -> Unit,
    sections: Set<GlossarySection> = emptySet()
) {
    val enabled by viewModel.enabled.collectAsState()
    val entries by viewModel.entries.collectAsState()
    val sourceLanguage by viewModel.sourceLanguage.collectAsState()
    // The entry being edited; a blank term opens the dialog for a new one.
    var editing by remember { mutableStateOf<GlossaryEntry?>(null) }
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
        PaperButton(stringResource(R.string.settings_names_add), { editing = GlossaryEntry("", "") })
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
                    Surface(onClick = { editing = entry }, color = Color.Transparent) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(entry.rendering, style = MaterialTheme.typography.titleMedium)
                            Text(entry.term, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    editing?.let { entry ->
        // The term being edited, or null for a new entry.
        val replacing = entry.term.ifEmpty { null }
        GlossaryEntryDialog(
            entry = entry,
            sourceLanguage = sourceLanguage,
            onSave = { term, rendering -> if (viewModel.save(term, rendering, replacing)) editing = null },
            onDelete = replacing?.let { { viewModel.delete(it); editing = null } },
            onDismiss = { editing = null }
        )
    }
}

/** Adds a name when [onDelete] is null, and edits [entry] otherwise. */
@Composable
private fun GlossaryEntryDialog(
    entry: GlossaryEntry,
    sourceLanguage: SourceLanguage,
    onSave: (String, String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var term by remember { mutableStateOf(entry.term) }
    var rendering by remember { mutableStateOf(entry.rendering) }
    PaperDialog(
        title = stringResource(if (onDelete == null) R.string.settings_names_add else R.string.settings_names_edit),
        onDismissRequest = onDismiss,
        confirm = DialogAction(stringResource(R.string.settings_save), enabled = term.isNotBlank() && rendering.isNotBlank()) { onSave(term, rendering) },
        dismiss = listOfNotNull(
            onDelete?.let { DialogAction(stringResource(R.string.settings_delete), onClick = it) },
            DialogAction(stringResource(R.string.settings_cancel), onClick = onDismiss)
        )
    ) {
        GlossaryEntryFields(term, { term = it }, rendering, { rendering = it }, sourceLanguage)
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
