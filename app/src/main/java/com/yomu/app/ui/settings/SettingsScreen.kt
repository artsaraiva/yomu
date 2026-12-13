package com.yomu.app.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.overlay.FontSizeSteps
import com.yomu.app.service.AutoModeStore
import com.yomu.app.service.LearningModeStore
import com.yomu.app.translation.AppDestination
import com.yomu.app.translation.Translator
import com.yomu.app.ui.AppLocale
import com.yomu.app.ui.home.Minus
import com.yomu.app.ui.theme.*

enum class SettingsSection(val route: String, @StringRes val title: Int, @StringRes val description: Int) {
    Translator("settings/translator", R.string.settings_section_translator_title, R.string.settings_section_translator_description),
    NameGlossary("settings/name-glossary", R.string.settings_section_names_title, R.string.settings_section_names_description),
    SavedWords("settings/saved-words", R.string.settings_section_saved_words_title, R.string.settings_section_saved_words_description),
    Advanced("settings/advanced", R.string.settings_section_advanced_title, R.string.settings_section_advanced_description)
}

/**
 * The Settings root (#550): the everyday reading choices set in place, then learning mode (#713) and Saved words (#716),
 * then Translator and Names, then Advanced and About. Rows registered translators add (#534) sit under Translation, their summaries read on opening.
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    saveToRecent: SaveToRecentViewModel,
    autoMode: AutoModeViewModel,
    learningMode: LearningModeViewModel,
    onBack: () -> Unit,
    onOpen: (SettingsSection) -> Unit,
    onOpenDestination: (AppDestination) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val saving by saveToRecent.enabled.collectAsState()
    val autoModeOn by autoMode.enabled.collectAsState()
    val learningOn by learningMode.enabled.collectAsState()
    val translatorRows = remember(viewModel) { viewModel.translatorRows() }
    val summaries = remember(translatorRows) { translatorRows.map { it.summary() } }
    var languageOpen by rememberSaveable { mutableStateOf(false) }
    var appLanguageOpen by rememberSaveable { mutableStateOf(false) }
    var aboutOpen by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val resources = context.resources
    var appLanguage by remember { mutableStateOf(AppLocale.current(context)) }
    LaunchedEffect(Unit) { viewModel.refreshSlots() }
    SettingsPage(stringResource(R.string.settings_title), onBack = onBack) {
        SettingsGroup(stringResource(R.string.settings_group_reading)) {
            SettingsEntry(stringResource(R.string.settings_language), languageRowLabel(state.sourceLanguage, state.targetLanguage, state.pendingSourceLanguage), onClick = { languageOpen = true })
            GroupDivider()
            TextSizeRow(state.fontSizeScale, viewModel::setFontSizeScale)
            GroupDivider()
            ThemeRow(state.theme, viewModel::setTheme)
            GroupDivider()
            SwitchRow(stringResource(R.string.settings_page_recall_title), stringResource(R.string.settings_page_recall_description), state.pageRecall, viewModel::setPageRecall)
            GroupDivider()
            SwitchRow(stringResource(R.string.settings_auto_mode_title), stringResource(AutoModeStore.description(state.activeTranslator == Translator.NETWORK_ID)), autoModeOn, autoMode::setEnabled)
            GroupDivider()
            SwitchRow(stringResource(R.string.settings_save_to_recent_title), stringResource(R.string.settings_save_to_recent_description), saving, saveToRecent::setEnabled)
        }
        SettingsGroup(stringResource(R.string.settings_group_learning)) {
            SwitchRow(stringResource(R.string.settings_learning_mode_title), stringResource(LearningModeStore.DESCRIPTION), learningOn, learningMode::setEnabled)
            GroupDivider()
            SettingsEntry(stringResource(SettingsSection.SavedWords.title), stringResource(SettingsSection.SavedWords.description), onClick = { onOpen(SettingsSection.SavedWords) })
        }
        SettingsGroup(stringResource(R.string.settings_group_translation)) {
            SettingsEntry(stringResource(SettingsSection.Translator.title), state.translatorSummary(resources), onClick = { onOpen(SettingsSection.Translator) })
            GroupDivider()
            SettingsEntry(stringResource(SettingsSection.NameGlossary.title), stringResource(SettingsSection.NameGlossary.description), onClick = { onOpen(SettingsSection.NameGlossary) })
            translatorRows.zip(summaries).forEach { (row, summary) ->
                GroupDivider()
                SettingsEntry(row.title, summary, onClick = { onOpenDestination(row.destination) })
            }
        }
        SettingsGroup(stringResource(R.string.settings_group_more)) {
            SettingsEntry(stringResource(R.string.settings_app_language), appLanguageLabel(resources, appLanguage), onClick = { appLanguageOpen = true })
            GroupDivider()
            SettingsEntry(stringResource(SettingsSection.Advanced.title), stringResource(SettingsSection.Advanced.description), onClick = { onOpen(SettingsSection.Advanced) })
            GroupDivider()
            SettingsEntry(stringResource(R.string.settings_about), stringResource(R.string.settings_about_summary, appVersion()), onClick = { aboutOpen = true })
        }
    }
    if (languageOpen) {
        LanguageSheet(
            source = state.sourceLanguage,
            target = state.targetLanguage,
            sourceUnavailable = { state.sourceLanguageUnavailable(resources, it) },
            targetUnavailable = { state.languageUnavailable(resources, it) },
            onChooseSource = viewModel::setSourceLanguage,
            onChooseTarget = viewModel::setTargetLanguage,
            onDismiss = { languageOpen = false },
            offerOpen = state.languageOffer != null || state.sourceLanguageOffer != null
        )
    }
    state.languageOffer?.let {
        LanguageOfferDialog(it, state.targetLanguage, viewModel::acceptLanguageOffer, viewModel::declineLanguageOffer)
    }
    state.sourceLanguageOffer?.let {
        SourceLanguageOfferDialog(it, state.sourceLanguage, viewModel::acceptSourceLanguageOffer, viewModel::dismissSourceLanguageOffer, state.onMeteredNetwork)
    }
    if (appLanguageOpen) {
        AppLanguageSheet(
            selected = appLanguage,
            onChoose = { chosen ->
                appLanguage = chosen
                AppLocale.apply(context, chosen)
            },
            onDismiss = { appLanguageOpen = false }
        )
    }
    if (aboutOpen) AboutSheet { aboutOpen = false }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    SectionLabel(title, Modifier.padding(start = 4.dp, top = 8.dp))
    PaperSurface(Modifier.fillMaxWidth()) { Column(content = content) }
}

@Composable
private fun GroupDivider() = Divider(Modifier.padding(horizontal = 16.dp))

/** A row that opens a page or sheet, [description] under its title. */
@Composable
private fun SettingsEntry(title: String, description: String, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(onClick = onClick, color = Color.Transparent) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(description, style = MaterialTheme.typography.bodySmall, color = muted)
            }
            Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = muted)
        }
    }
}

@Composable
private fun TextSizeRow(scale: Float, onChange: (Float) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.settings_text_size), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        val smaller = FontSizeSteps.smaller(scale)
        val larger = FontSizeSteps.larger(scale)
        IconButton(onClick = { onChange(smaller) }, enabled = smaller < scale) {
            Icon(Minus, contentDescription = stringResource(R.string.settings_text_smaller))
        }
        Text(
            FontSizeSteps.label(scale),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 48.dp).semantics { liveRegion = LiveRegionMode.Polite }
        )
        IconButton(onClick = { onChange(larger) }, enabled = larger > scale) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.settings_text_larger))
        }
    }
}

/** System, Day paper, Night paper as one segmented row. */
@Composable
private fun ThemeRow(theme: String, onChange: (String) -> Unit) {
    val labels = mapOf(
        "system" to stringResource(R.string.settings_theme_system),
        "day" to stringResource(R.string.settings_theme_day),
        "night" to stringResource(R.string.settings_theme_night)
    )
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleSmall)
        PaperSegments(labels.keys.toList(), theme, { labels.getValue(it) }, onSelect = onChange)
    }
}

/** A settings screen: [title] and Back pinned in a [PaperScreen] header, [description] and [content] scrolling under it. */
@Composable
internal fun SettingsPage(title: String, description: String? = null, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    PaperScreen(title, scroll, onBack = onBack) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            content()
        }
    }
}

@Composable
internal fun SettingRow(label: String, description: String, control: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val text: @Composable () -> Unit = {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (maxWidth < 600.dp) {
            Column { text(); Spacer(Modifier.height(8.dp)); control() }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { text() }
                Spacer(Modifier.width(16.dp))
                Box(Modifier.weight(1f)) { control() }
            }
        }
    }
}
