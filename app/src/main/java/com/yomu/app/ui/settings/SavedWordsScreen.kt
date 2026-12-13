package com.yomu.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.app.ui.theme.*

/** The Saved words screen (#716), reached from Settings › Learning. */
@Composable
fun SavedWordsScreen(viewModel: SavedWordsViewModel, onBack: () -> Unit) {
    val words by viewModel.words.collectAsState()
    SavedWordsContent(words, viewModel::delete, onBack)
}

/**
 * The saved [words], newest first, in one card, each with its reading, first meaning and the sentence it was met in, and
 * a delete button that asks before [onDelete]; null [words] are still loading. Actions on the whole list, such as
 * exports, go in the header's action slot.
 */
@Composable
internal fun SavedWordsContent(words: List<SavedWordEntity>?, onDelete: (SavedWordEntity) -> Unit, onBack: () -> Unit) {
    var deleting by remember { mutableStateOf<SavedWordEntity?>(null) }
    val list = rememberLazyListState()
    PaperScreen("Saved words", list, onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when {
                words == null -> item { PaperLoading("Loading saved words…") }
                words.isEmpty() -> item {
                    Text(
                        "No saved words yet. With learning mode on, tap a word in a Japanese bubble and choose Save word.",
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
    deleting?.let { word ->
        PaperDialog(
            title = "Delete ${word.dictionaryForm}?",
            onDismissRequest = { deleting = null },
            confirm = DialogAction("Delete") { deleting = null; onDelete(word) },
            dismiss = listOf(DialogAction("Keep") { deleting = null })
        ) { Text("It leaves your saved words. You can save it again from a bubble.") }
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
        IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, contentDescription = "Delete ${word.dictionaryForm}", tint = muted) }
    }
}
