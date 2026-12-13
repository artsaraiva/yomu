package com.yomu.app.ui.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.export.AnkiSend
import com.yomu.app.export.ankiSendMessage
import com.yomu.app.export.exportShareIntent
import com.yomu.app.ui.theme.DialogAction
import com.yomu.app.ui.theme.PaperDialog
import com.yomu.app.ui.theme.PaperSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One way to export the saved words: a row of the Saved words Export sheet, [title] over [detail], that runs [onClick].
 * Each export is one entry of the list the screen passes to [SavedWordsContent].
 */
data class SavedWordsExport(val title: String, val detail: String, val onClick: () -> Unit)

/** The Export sheet: a row for each of [exports], in order. Picking one closes the sheet, then runs it. */
@Composable
internal fun SavedWordsExportSheet(exports: List<SavedWordsExport>, onDismiss: () -> Unit) {
    PaperSheet(stringResource(R.string.settings_saved_words_export), onDismiss) {
        exports.forEach { export ->
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button) { onDismiss(); export.onClick() }
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(export.title, style = MaterialTheme.typography.titleSmall)
                Text(export.detail, style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
    }
}

/**
 * What came of Send to Anki, [result]. When the words didn't reach AnkiDroid it offers the Anki file, [onShareFile],
 * instead.
 */
@Composable
internal fun AnkiSendDialog(result: AnkiSend, onShareFile: () -> Unit, onDismiss: () -> Unit) {
    val ok = DialogAction(stringResource(R.string.settings_ok), onClick = onDismiss)
    val shareFile = DialogAction(stringResource(R.string.settings_anki_share_file)) { onDismiss(); onShareFile() }
    val notNow = DialogAction(stringResource(R.string.settings_not_now), onClick = onDismiss)
    PaperDialog(
        title = stringResource(R.string.settings_send_to_anki),
        onDismissRequest = onDismiss,
        confirm = if (result.offersFile) shareFile else ok,
        dismiss = if (result.offersFile) listOf(notNow) else emptyList()
    ) { Text(ankiSendMessage(LocalContext.current.resources, result)) }
}

/** The share sheet for [text], an Anki import file, written off the main thread. */
internal suspend fun Context.ankiFileShareIntent(text: String): Intent = withContext(Dispatchers.IO) {
    exportShareIntent("yomu-saved-words.txt", "text/plain", text.encodeToByteArray(), getString(R.string.settings_anki_file_share))
}
