package com.yomu.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.PickerGroup
import com.yomu.app.translation.TranslatorPickerEntry
import com.yomu.app.ui.theme.LocalYomuColors
import com.yomu.app.ui.theme.PaperButton

internal const val KIT_TITLE = "Download the reading kit"
internal const val KIT_CAPTION = "Finds the speech bubbles, reads the Japanese and translates it."

// Metered also covers a hotspot or Wi-Fi marked metered, so this doesn't claim mobile data.
private const val DATA_LIMIT_WARNING = "This connection may have a data limit."

/**
 * Setup's open second step (#547): the three models as one download, with what is inside behind a disclosure. Only the
 * translator can be changed here, since it is the one a reader has a reason to choose; the other two change in Settings.
 */
@Composable
internal fun KitStep(
    state: HomeUiState,
    onDownload: () -> Unit,
    onChangeTranslator: () -> Unit,
    onChooseTranslator: (String?) -> Unit,
    onPickEntry: (PickerGroup, TranslatorPickerEntry) -> Unit,
    onConnection: (Connection) -> Unit,
    onContinueOnMeteredData: () -> Unit
) {
    // Kept current while the step is up: Wi-Fi can drop or come back without the app pausing (#637).
    WatchMeteredNetwork(onConnection)
    val kit = state.setupKit()
    var contentsOpen by rememberSaveable { mutableStateOf(false) }
    ActiveStep(2, KIT_TITLE, KIT_CAPTION) {
        KitProgress(kit)
        when (val stage = state.kitStage()) {
            KitStage.Downloading -> Unit
            is KitStage.Paused -> when (stage.pause) {
                // Not the accent: spending the data is the reader's choice, not the step's next move, and Wi-Fi resumes it anyway.
                KitPause.DataLimit -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StepWarning(DATA_LIMIT_WARNING)
                    Text("Paused. It carries on by itself on Wi-Fi.", style = MaterialTheme.typography.bodyMedium)
                    PaperButton("Continue download", onContinueOnMeteredData, Modifier.fillMaxWidth())
                }
                KitPause.Offline ->
                    Text("No connection. The download carries on by itself once one is back.", style = MaterialTheme.typography.bodyMedium)
            }
            KitStage.Failed -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StepError("Couldn't download. Check your connection and storage.")
                // Wi-Fi dropping is a common cause, and Try again would then fetch the rest over mobile data.
                if (state.onMeteredNetwork) StepWarning(DATA_LIMIT_WARNING)
                PrimaryStepAction("Try again", onDownload)
            }
            is KitStage.SetUpTranslator -> TranslatorEntries(stage.group, onPickEntry)
            is KitStage.TooBig, is KitStage.Ready -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (stage is KitStage.TooBig) StepError("${stage.row.deliverable.name} is too big for this phone.")
                if (state.setupLowMemory) StepWarning("This phone has little memory. Yomu may close while translating.")
                if (state.onMeteredNetwork && !kit.downloaded) StepWarning(DATA_LIMIT_WARNING)
                if (stage is KitStage.TooBig) PrimaryStepAction("Change translator", onChangeTranslator)
                else PrimaryStepAction(if (kit.downloaded) "Continue" else "Download", onDownload)
            }
        }
        Divider()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ContentsHeader(contentsOpen) { contentsOpen = !contentsOpen }
            if (contentsOpen) {
                kit.rows.forEach { row -> KitRow(row, canChange = row.type == ModelType.LLM && !kit.running, onChangeTranslator) }
                if (!kit.running) TranslatorChoice(state, onChooseTranslator)
            }
        }
    }
}

/**
 * The kit's size, and once the download starts one bar and one count for the whole kit: an empty bar before then reads
 * as stuck (#630). TalkBack hears the download start and end, not each update.
 */
@Composable
private fun KitProgress(kit: SetupKit) {
    Column(
        Modifier.clearAndSetSemantics {
            contentDescription = kit.announcement()
            liveRegion = LiveRegionMode.Polite
        },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (kit.running) LinearProgressIndicator(
            progress = kit.fraction,
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            color = Color(LocalYomuColors.current.accent),
            // The default track is the card's own colour, which hides how much is left.
            trackColor = MaterialTheme.colorScheme.outlineVariant
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(kit.progressText(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (kit.asksToKeepOpen) Text("Keep Yomu open", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ContentsHeader(open: Boolean, onToggle: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle).heightIn(min = 48.dp)
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("What's inside", color = muted, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
        Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null, tint = muted)
    }
}

@Composable
private fun KitRow(row: SetupModelRow, canChange: Boolean, onChange: () -> Unit) {
    val colors = LocalYomuColors.current
    val alarming = row.state == SetupModelState.Failed || row.state == SetupModelState.TooBig
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.weight(1f).semantics(mergeDescendants = true) { stateDescription = row.spokenState() },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when {
                row.state == SetupModelState.Done -> Icon(Icons.Default.Check, null, Modifier.size(20.dp), Color(colors.success))
                alarming -> Icon(Icons.Default.Warning, null, Modifier.size(20.dp), MaterialTheme.colorScheme.error)
                else -> Icon(DownloadArrow, null, Modifier.size(20.dp))
            }
            Column {
                Text(row.slot)
                Text(
                    row.detail(), style = MaterialTheme.typography.bodySmall,
                    color = if (alarming) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (canChange) {
            TextButton(
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                onClick = onChange, modifier = Modifier.semantics { contentDescription = "Change translator" }
            ) { Text("Change") }
        }
    }
}

/** Offers each other translator in place of the phone model, or the phone model back once one is chosen (#536). */
@Composable
private fun TranslatorChoice(state: HomeUiState, onChoose: (String?) -> Unit) {
    val textColors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    Column {
        state.setupTranslatorOffers().forEach { group ->
            TextButton(colors = textColors, onClick = { onChoose(group.translatorId) }) {
                Text("Translate on ${group.name.replaceFirstChar(Char::lowercase)} instead")
            }
        }
        if (state.setupTranslatorId != null) {
            Text("No translation model is downloaded to this phone.", style = MaterialTheme.typography.bodySmall)
            TextButton(colors = textColors, onClick = { onChoose(null) }) { Text("Translate on this phone instead") }
        }
    }
}

/**
 * The chosen translator's picker entries: one that isn't set up opens its screen, and picking a model finishes this step.
 * A lone entry, such as the server's setup, is the step's next action; a list of models is a choice, so none is put first.
 */
@Composable
private fun TranslatorEntries(group: PickerGroup, onPick: (PickerGroup, TranslatorPickerEntry) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(group.name, style = MaterialTheme.typography.titleMedium)
        val only = group.entries.singleOrNull()
        if (only != null) {
            only.subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            PrimaryStepAction(only.name, { onPick(group, only) })
        } else {
            group.entries.forEach { entry ->
                PaperButton(entry.subtitle?.let { "${entry.name} · $it" } ?: entry.name, { onPick(group, entry) }, Modifier.fillMaxWidth())
            }
        }
    }
}
