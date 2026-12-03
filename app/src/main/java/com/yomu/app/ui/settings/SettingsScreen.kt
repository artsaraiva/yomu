package com.yomu.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yomu.app.overlay.FontSizeSteps
import com.yomu.app.service.AutoModeStore
import com.yomu.app.translation.AppDestination
import com.yomu.app.translation.Translator
import com.yomu.app.ui.home.Minus
import com.yomu.app.ui.theme.*

enum class SettingsSection(val route: String, val title: String, val description: String) {
    Translator("settings/translator", "Translator", "A model on this phone, or your own server."),
    NameGlossary("settings/name-glossary", "Names", "Names Yomu always translates the same way."),
    Advanced("settings/advanced", "Advanced", "Bubble finding, text reading, speed and memory.")
}

private const val REPOSITORY = "https://github.com/artsaraiva/yomu"

/**
 * The Settings root (#550): the everyday reading choices set in place, then Translator and Names, then Advanced and
 * About. Rows registered translators add (#534) sit under Translation, their summaries read on opening.
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    saveToRecent: SaveToRecentViewModel,
    autoMode: AutoModeViewModel,
    onBack: () -> Unit,
    onOpen: (SettingsSection) -> Unit,
    onOpenDestination: (AppDestination) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val saving by saveToRecent.enabled.collectAsState()
    val autoModeOn by autoMode.enabled.collectAsState()
    val translatorRows = remember(viewModel) { viewModel.translatorRows() }
    val summaries = remember(translatorRows) { translatorRows.map { it.summary() } }
    var languageOpen by rememberSaveable { mutableStateOf(false) }
    var aboutOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.refreshSlots() }
    SettingsPage("Settings", onBack = onBack) {
        SettingsGroup("Reading") {
            SettingsEntry("Language", value = state.targetLanguage.promptName, onClick = { languageOpen = true })
            GroupDivider()
            TextSizeRow(state.fontSizeScale, viewModel::setFontSizeScale)
            GroupDivider()
            ThemeRow(state.theme, viewModel::setTheme)
            GroupDivider()
            SwitchRow("Reuse translated pages", "A page you already translated shows at once.", state.pageRecall, viewModel::setPageRecall)
            GroupDivider()
            SwitchRow("Auto mode", AutoModeStore.description(state.activeTranslator == Translator.NETWORK_ID), autoModeOn, autoMode::setEnabled)
            GroupDivider()
            SwitchRow("Keep pages in Recent", "Saved on this phone only. When off, new pages aren't saved.", saving, saveToRecent::setEnabled)
        }
        SettingsGroup("Translation") {
            SettingsEntry(SettingsSection.Translator.title, state.translatorSummary(), onClick = { onOpen(SettingsSection.Translator) })
            UseRecommended(state.recommendation, viewModel::useRecommended, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp).fillMaxWidth())
            GroupDivider()
            SettingsEntry(SettingsSection.NameGlossary.title, SettingsSection.NameGlossary.description, onClick = { onOpen(SettingsSection.NameGlossary) })
            translatorRows.zip(summaries).forEach { (row, summary) ->
                GroupDivider()
                SettingsEntry(row.title, summary, onClick = { onOpenDestination(row.destination) })
            }
        }
        SettingsGroup("More") {
            SettingsEntry(SettingsSection.Advanced.title, SettingsSection.Advanced.description, onClick = { onOpen(SettingsSection.Advanced) })
            GroupDivider()
            SettingsEntry("About", "Yomu v${appVersion()} · licence · report a problem", onClick = { aboutOpen = true })
        }
    }
    if (languageOpen) {
        LanguageSheet(state.targetLanguage, state::languageUnavailable, viewModel::setTargetLanguage) { languageOpen = false }
    }
    state.languageOffer?.let {
        LanguageOfferDialog(it, state.targetLanguage, viewModel::acceptLanguageOffer, viewModel::declineLanguageOffer)
    }
    if (aboutOpen) AboutSheet { aboutOpen = false }
}

@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    return remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() }
    )
    PaperSurface(Modifier.fillMaxWidth()) { Column(content = content) }
}

@Composable
private fun GroupDivider() = Divider(Modifier.padding(horizontal = 16.dp))

/** A row that opens a page or sheet: [description] under the title, or a short [value] beside it. */
@Composable
private fun SettingsEntry(title: String, description: String? = null, value: String? = null, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(onClick = onClick, color = Color.Transparent) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
            }
            value?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = muted) }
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
        Text("Text size", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        val smaller = FontSizeSteps.smaller(scale)
        val larger = FontSizeSteps.larger(scale)
        IconButton(onClick = { onChange(smaller) }, enabled = smaller < scale) {
            Icon(Minus, contentDescription = "Smaller text")
        }
        Text(
            FontSizeSteps.label(scale),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 48.dp).semantics { liveRegion = LiveRegionMode.Polite }
        )
        IconButton(onClick = { onChange(larger) }, enabled = larger > scale) {
            Icon(Icons.Default.Add, contentDescription = "Larger text")
        }
    }
}

/** System, Day paper, Night paper as one segmented row; the Material 3 in use has no segmented button yet. */
@Composable
private fun ThemeRow(theme: String, onChange: (String) -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    // Ink on raised paper: the paper colours leave no tinted container that reads as chosen.
    val colors = LocalYomuColors.current
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Theme", style = MaterialTheme.typography.titleSmall)
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).border(1.dp, outline, RoundedCornerShape(50)).clip(RoundedCornerShape(50)).selectableGroup()
        ) {
            listOf("system" to "System", "day" to "Day paper", "night" to "Night paper").forEachIndexed { index, (mode, label) ->
                if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(outline))
                val selected = theme == mode
                Box(
                    Modifier.weight(1f).heightIn(min = 44.dp)
                        .background(if (selected) Color(colors.ink) else Color.Transparent)
                        .selectable(selected, role = Role.RadioButton, onClick = { onChange(mode) }),
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, color = if (selected) Color(colors.paperRaised) else Color.Unspecified)
                }
            }
        }
    }
}

@Composable
private fun AboutSheet(onDismiss: () -> Unit) {
    val uri = LocalUriHandler.current
    PaperSheet("About", onDismiss) {
        Text(
            "Yomu v${appVersion()}",
            style = MaterialTheme.typography.bodyMedium,
            // Lined up with the rows' titles, which leave room for a check.
            modifier = Modifier.padding(start = 52.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
        )
        PaperSheetRow("Source code and licence", "Free software under the GNU AGPL-3.0", checked = false) { uri.openUri(REPOSITORY) }
        PaperSheetRow("Report a problem", "Opens a new issue on GitHub", checked = false) { uri.openUri("$REPOSITORY/issues/new") }
    }
}

@Composable
internal fun SettingsPage(title: String, description: String? = null, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            onBack?.let { IconButton(onClick = it) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } }
            Text(title, style = MaterialTheme.typography.headlineLarge)
        }
        description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        content()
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
