package com.yomu.app.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.ui.settings.SaveToRecentViewModel
import com.yomu.app.translation.AppDestination
import com.yomu.app.ui.settings.SettingsSection
import com.yomu.app.ui.theme.*

private const val RECENT_ON_HOME = 3

/**
 * Home: Yomu's name over the reading control, the language and translator rows, and the latest saved pages. Settings
 * is the corner button and the whole of Recent is behind See all, so Home needs no navigation bar (#546).
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    saveToRecent: SaveToRecentViewModel,
    onRequestScreenCapture: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSection: (SettingsSection) -> Unit,
    onOpenRecent: () -> Unit,
    onOpenDestination: (AppDestination) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val saving by saveToRecent.enabled.collectAsState()
    val openRecent = rememberOpenRecent()
    // Home leaves composition while Settings is open, and returning there doesn't resume the activity.
    LaunchedEffect(Unit) { viewModel.refreshSlots() }
    state.translatorConfirm?.let {
        TranslatorConfirmDialog(it.confirm, { viewModel.acceptTranslatorConfirm()?.let(onOpenDestination) }, viewModel::declineTranslatorConfirm)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            HomeHeader(onOpenSettings) {
                state.homeAction?.let { HomeAction(it.label) { onOpenDestination(it.destination) } }
            }
        }
        // Above the reading control: it says why Yomu closed last time before the reader starts again (#594).
        state.crashOffer?.let { offer -> item { CrashCard(offer, viewModel::answerCrashOffer) } }
        item { ReadingHero(state, onRequestScreenCapture, viewModel::stopService, viewModel::openSetup) }
        if (state.serviceError) item {
            PaperError(stringResource(R.string.home_service_error), viewModel::dismissServiceError)
        }
        if (state.readingStatus != ReadingStatus.NotReady) item {
            ReadingChoices(
                state,
                viewModel::pickTranslationModel,
                { group, entry -> viewModel.pickTranslatorEntry(group, entry)?.let(onOpenDestination) },
                onOpenSection,
                viewModel::chooseSourceLanguage,
                viewModel::chooseLanguage
            )
        }
        // Shown while saving is off even before any page was saved, so Home says why none is kept.
        if (state.historyLoading || state.historyError || state.hasRead || !saving) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.home_recent), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                        // It counts saved pages, so while saving is off it would undercount what was translated today (#454).
                        if (saving) pagesTodayLabel(LocalContext.current.resources, state.pagesTranslatedToday)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (state.translations.isNotEmpty()) {
                        TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface), onClick = onOpenRecent) { Text(stringResource(R.string.home_see_all)) }
                    }
                }
            }
            if (!saving) item {
                Text(stringResource(R.string.home_saving_off), style = MaterialTheme.typography.bodySmall)
            }
            when {
                state.historyLoading -> item { PaperLoading(stringResource(R.string.home_recent_loading)) }
                state.historyError -> item { PaperError(stringResource(R.string.home_recent_load_error), viewModel::loadRecentHistory) }
                // Not while saving is off: the next translation won't appear, and the note above says why.
                state.translations.isEmpty() -> if (saving) item {
                    PaperEmpty(stringResource(R.string.home_recent_empty))
                }
                else -> item { RecentCard(state.translations.take(RECENT_ON_HOME), openRecent::open) }
            }
        }
    }
    openRecent.Sheet(state.translations)
}

/** Reserve the corner for Settings. A translator action that cannot fit beside the title gets its own row. */
@Composable
private fun HomeHeader(onOpenSettings: () -> Unit, action: @Composable () -> Unit) {
    Layout(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        content = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                YomuMark(36.dp)
                Text(stringResource(R.string.home_app_name), style = MaterialTheme.typography.headlineMedium, maxLines = 1, modifier = Modifier.semantics { heading() })
            }
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.home_settings)) }
            Box { action() }
        }
    ) { children, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = 12.dp.roundToPx()
        val gear = children[1].measure(loose)
        val end = constraints.maxWidth - gear.width
        val title = children[0].measure(loose.copy(maxWidth = (end - gap).coerceAtLeast(0)))
        val button = children[2].measure(loose)
        val wrap = title.width + button.width + 2 * gap > end
        val row = maxOf(constraints.minHeight, title.height, gear.height, if (wrap) 0 else button.height)
        layout(constraints.maxWidth, row + if (wrap) button.height else 0) {
            title.placeRelative(0, (row - title.height) / 2)
            gear.placeRelative(end, (row - gear.height) / 2)
            if (wrap) button.placeRelative(constraints.maxWidth - button.width, row)
            else button.placeRelative(end - gap - button.width, (row - button.height) / 2)
        }
    }
}

/**
 * A translator's Home action, such as Set up server: quiet ink text in the top row (#543), like See all, so Start
 * reading stays Home's one accent action (#640).
 */
@Composable
internal fun HomeAction(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    ) {
        Icon(Sparkle, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}
