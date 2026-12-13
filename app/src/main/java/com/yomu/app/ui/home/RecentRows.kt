package com.yomu.app.ui.home

import android.text.format.DateUtils
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.db.entities.TranslationEntity
import com.yomu.app.ui.theme.PaperSheet
import com.yomu.app.ui.theme.PaperSurface
import java.text.DateFormat
import java.util.Date

/** The saved page whose full text is open, remembered by id so it survives the list changing under it. */
internal class OpenRecent(private val id: MutableState<Long?>) {
    fun open(translation: TranslationEntity) { id.value = translation.id }

    /** Shows the open page's sheet, if it is still among [translations]. */
    @Composable
    fun Sheet(translations: List<TranslationEntity>) {
        translations.firstOrNull { it.id == id.value }?.let { RecentTextSheet(it) { id.value = null } }
    }
}

@Composable
internal fun rememberOpenRecent(): OpenRecent {
    val id = rememberSaveable { mutableStateOf<Long?>(null) }
    return remember(id) { OpenRecent(id) }
}

/** Saved pages in one card, divided by `edge` lines, each saying when it was saved as [time] writes it. */
@Composable
internal fun RecentCard(
    translations: List<TranslationEntity>,
    onOpen: (TranslationEntity) -> Unit,
    time: (TranslationEntity) -> String = ::savedAt
) {
    PaperSurface(Modifier.fillMaxWidth()) {
        Column {
            translations.forEachIndexed { index, translation ->
                if (index > 0) Divider(Modifier.padding(horizontal = 16.dp))
                RecentRow(translation, time(translation)) { onOpen(translation) }
            }
        }
    }
}

/** A saved page: the first two lines of its translation, and when ([time]), how many bubbles and which language. */
@Composable
private fun RecentRow(translation: TranslationEntity, time: String, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(onClick = onClick, color = Color.Transparent) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    remember(translation.translatedText) { recentPreview(translation.translatedText) },
                    maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    recentDetail(LocalContext.current.resources, time, translation.bubbleCount, translation.sourceLanguage, translation.targetLanguage),
                    style = MaterialTheme.typography.bodySmall,
                    color = muted
                )
            }
            Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = muted)
        }
    }
}

@Composable
private fun RecentTextSheet(translation: TranslationEntity, onDismiss: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    PaperSheet(stringResource(R.string.home_recent_translation_sheet), onDismiss) {
        SelectionContainer {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    recentDetail(LocalContext.current.resources, savedAt(translation), translation.bubbleCount, translation.sourceLanguage, translation.targetLanguage),
                    style = MaterialTheme.typography.bodySmall,
                    color = muted
                )
                remember(translation.translatedText) { recentBubbles(translation.translatedText) }.forEach { bubble ->
                    Column {
                        Text(bubble.translated, style = MaterialTheme.typography.bodyLarge)
                        if (bubble.original.isNotBlank()) Text(bubble.original, style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                }
            }
        }
    }
}

/** When a page was saved, where no heading gives its day: today's pages the time alone, older ones the date too. */
private fun savedAt(translation: TranslationEntity): String {
    val format = if (DateUtils.isToday(translation.createdAt)) DateFormat.getTimeInstance(DateFormat.SHORT)
    else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
    return format.format(Date(translation.createdAt))
}

/** The time of day a page was saved, for a page under its day's heading. */
internal fun clockTime(translation: TranslationEntity): String =
    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(translation.createdAt))
