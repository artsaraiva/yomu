package com.yomu.app.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yomu.app.db.entities.TranslationEntity
import com.yomu.app.ui.theme.*
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Every saved page, newest first under the day it was saved on (#628), and the one place Recent is cleared from. */
@Composable
fun RecentScreen(viewModel: HomeViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    val openRecent = rememberOpenRecent()
    var confirmClear by remember { mutableStateOf(false) }
    val quiet = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    val now by rememberNow()
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val days = remember(state.translations, zone) { recentDays(state.translations, zone) }
    if (confirmClear) {
        PaperDialog(
            title = "Clear recent translations?",
            onDismissRequest = { confirmClear = false },
            confirm = DialogAction("Clear") { confirmClear = false; viewModel.clearHistory() },
            dismiss = listOf(DialogAction("Keep") { confirmClear = false })
        ) { Text("This removes your saved translations from this phone.") }
    }
    val list = rememberLazyListState()
    val clear: @Composable () -> Unit = { TextButton(colors = quiet, onClick = { confirmClear = true }) { Text("Clear") } }
    PaperScreen("Recent", list, onBack = onBack, action = clear.takeIf { state.translations.isNotEmpty() && !state.clearing }) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.clearing) item {
                PaperLoading("Clearing recent translations…")
            } else if (state.clearError) item {
                PaperError("Couldn't clear Recent. Your translations are still saved.", viewModel::clearHistory)
            }
            when {
                state.historyLoading -> item { PaperLoading("Loading recent translations…") }
                state.historyError -> item { PaperError("Couldn't load recent translations.", viewModel::loadRecentHistory) }
                state.translations.isEmpty() -> item { Text("No saved translations.", style = MaterialTheme.typography.bodyMedium) }
                else -> days.forEach { day ->
                    item(key = "heading ${day.date}") {
                        SectionLabel(recentDayHeading(day.date, today, Locale.getDefault()), Modifier.padding(start = 4.dp, top = 8.dp))
                    }
                    item(key = "pages ${day.date}") {
                        // The heading already gives an earlier day's date, so its pages say only the time. Only today's
                        // card reads the clock, so the minute's tick leaves the other days' cards as they were.
                        val time: (TranslationEntity) -> String =
                            if (day.date == today) { page -> recentAgo(page.createdAt, now) } else ::clockTime
                        RecentCard(day.pages, openRecent::open, time)
                    }
                }
            }
        }
    }
    openRecent.Sheet(state.translations)
}

/** The time now, brought up to date each minute, so how long ago a page was saved, and which day is today, keep up. */
@Composable
private fun rememberNow(): State<Long> = produceState(System.currentTimeMillis()) {
    while (true) {
        delay(MINUTE_MS)
        value = System.currentTimeMillis()
    }
}
