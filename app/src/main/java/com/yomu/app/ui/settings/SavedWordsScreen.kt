package com.yomu.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.app.export.AnkiDroidContentApi
import com.yomu.app.export.AnkiSend
import com.yomu.app.export.yomitanShareIntent
import com.yomu.app.ui.theme.*
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/**
 * The Saved words screen (#716), reached from Settings › Learning, with its exports (#717, #718). Send to Anki asks for
 * AnkiDroid's permission when it must, and a send that fails offers the Anki file instead.
 */
@Composable
fun SavedWordsScreen(viewModel: SavedWordsViewModel, onBack: () -> Unit) {
    val words by viewModel.words.collectAsState()
    val ankiSend by viewModel.ankiSend.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), viewModel::ankiPermissionAnswered)
    LaunchedEffect(ankiSend) { if (ankiSend == AnkiSend.NeedsPermission) askPermission.launch(AnkiDroidContentApi.PERMISSION) }
    val shareAnkiFile: () -> Unit = { scope.launch { context.startActivity(context.ankiFileShareIntent(viewModel.ankiFile())) } }
    val shareYomitan: () -> Unit = {
        scope.launch { context.startActivity(context.yomitanShareIntent(words.orEmpty(), ZonedDateTime.now())) }
    }
    val exports = listOf(
        SavedWordsExport(stringResource(R.string.settings_send_to_anki), stringResource(R.string.settings_send_to_anki_detail), viewModel::sendToAnki),
        SavedWordsExport(stringResource(R.string.settings_anki_file_title), stringResource(R.string.settings_anki_file_detail), shareAnkiFile),
        SavedWordsExport(stringResource(R.string.settings_export_yomitan), stringResource(R.string.settings_export_yomitan_detail), shareYomitan)
    )
    SavedWordsContent(words, viewModel::delete, onBack, exports)
    ankiSend?.takeIf { it != AnkiSend.NeedsPermission }?.let { AnkiSendDialog(it, shareAnkiFile, viewModel::dismissAnkiSend) }
}

/**
 * The saved [words], newest first, in one card, each with its reading, first meaning and the sentence it was met in, and
 * a delete button that asks before [onDelete]; null [words] are still loading. With words to export, the header's
 * Export button opens a sheet of [exports].
 */
@Composable
internal fun SavedWordsContent(
    words: List<SavedWordEntity>?,
    onDelete: (SavedWordEntity) -> Unit,
    onBack: () -> Unit,
    exports: List<SavedWordsExport> = emptyList()
) {
    var deleting by remember { mutableStateOf<SavedWordEntity?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val quiet = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    val export: @Composable () -> Unit = { TextButton(colors = quiet, onClick = { exporting = true }) { Text(stringResource(R.string.settings_saved_words_export)) } }
    PaperScreen(stringResource(SettingsSection.SavedWords.title), list, onBack = onBack, action = export.takeIf { !words.isNullOrEmpty() && exports.isNotEmpty() }) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when {
                words == null -> item { PaperLoading(stringResource(R.string.settings_saved_words_loading)) }
                words.isEmpty() -> item {
                    Text(
                        stringResource(R.string.settings_saved_words_empty),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                else -> item {
                    PaperSurface(Modifier.fillMaxWidth()) {
                        Column {
                            words.forEachIndexed { index, word ->
                                if (index > 0) Divider(Modifier.padding(horizontal = 16.dp))
                                SavedWordRow(word) { deleting = word }
                            }
                        }
                    }
                }
            }
        }
    }
    if (exporting) SavedWordsExportSheet(exports) { exporting = false }
    deleting?.let { word ->
        PaperDialog(
            title = stringResource(R.string.settings_saved_words_delete_title, word.dictionaryForm),
            onDismissRequest = { deleting = null },
            confirm = DialogAction(stringResource(R.string.settings_delete)) { deleting = null; onDelete(word) },
            dismiss = listOf(DialogAction(stringResource(R.string.settings_saved_words_keep)) { deleting = null })
        ) { Text(stringResource(R.string.settings_saved_words_delete_body)) }
    }
}

/** One saved word: the word and its reading, its first meaning, and the sentence it was saved from. */
@Composable
private fun SavedWordRow(word: SavedWordEntity, onDelete: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(word.dictionaryForm, style = MaterialTheme.typography.titleMedium)
                if (word.reading != word.dictionaryForm) Text(word.reading, style = MaterialTheme.typography.bodySmall, color = muted)
            }
            word.senses.firstOrNull()?.let { sense ->
                Text(sense.glosses.joinToString("; "), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
            Text(word.sentence, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = muted)
        }
        IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.settings_saved_words_delete_description, word.dictionaryForm), tint = muted) }
    }
}
