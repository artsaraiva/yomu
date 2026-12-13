package com.yomu.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.AppDestination
import com.yomu.app.translation.Translator
import com.yomu.app.ui.navigation.TranslatorPageSide
import com.yomu.app.ui.home.TranslatorConfirmDialog
import com.yomu.app.ui.inlineLabel
import com.yomu.app.ui.theme.PaperButton
import com.yomu.app.ui.theme.PaperSegments

/**
 * The one page that answers what translates the next page (#548): a model on this phone, the reader's server
 * (ADR-0023), or a translator that added its own side through [registered] (#567). Turning the control to a side hands
 * that side the pages as soon as it can take them; until then the page says who still has them. [openOn] is the side
 * to show first, a translator's id, or null for the one that has the pages; a registered side opens its screens
 * through [onOpenDestination].
 */
@Composable
fun TranslatorSettings(
    settings: SettingsViewModel,
    server: ProvidersViewModel,
    registered: List<TranslatorPageSide>,
    openOn: String?,
    onOpenDestination: (AppDestination) -> Unit,
    onBack: () -> Unit
) {
    val state by settings.uiState.collectAsState()
    val serverState by server.state.collectAsState()
    val sides = remember(registered) { pageSides(registered.map { it.translatorId }) }
    val labels = remember(registered) { registered.associate { it.translatorId to it.label } }
    // Held once the page opens: a new server address hands the pages back to the phone, and the fields must stay put.
    var side by rememberSaveable { mutableStateOf(openOn?.takeIf { it in sides } ?: openingSide(state.activeTranslator, sides)) }
    // The server's fields decide who translates as they change, so each change re-reads who has the pages.
    LaunchedEffect(serverState) { settings.refreshSlots() }
    val resources = LocalContext.current.resources
    val subtitle = stringResource(R.string.translator_page_subtitle, stringResource(state.sourceLanguage.inlineLabel), stringResource(state.targetLanguage.inlineLabel))
    SettingsPage(stringResource(SettingsSection.Translator.title), subtitle, onBack) {
        PaperSegments(sides, side, { sideLabel(resources, it, labels) }) {
            side = it
            settings.useSide(it)
        }
        sideNote(resources, side, state.activeTranslator, serverState.ready, labels)?.let { note ->
            SideNote(note, onUseServer = settings::useServer.takeIf { side == Translator.NETWORK_ID && serverState.ready })
        }
        when (side) {
            Translator.ON_DEVICE_ID -> {
                state.modelRecoveryWarning?.let { RecoveryWarning(it) }
                PhoneModelList(
                    state, { settings.pickModel(ModelType.LLM, it) }, settings::cancelDownload, settings::deleteModel, settings::useRecommended,
                    settings::setShowAllModels
                )
            }
            Translator.NETWORK_ID -> ServerSetup(serverState, server) {
                server.pickModel(it)
                settings.useServer()
            }
            else -> registered.firstOrNull { it.translatorId == side }?.content?.invoke(onOpenDestination)
        }
    }
    state.translatorConfirm?.let { TranslatorConfirmDialog(it, settings::acceptTranslatorConfirm, settings::declineTranslatorConfirm) }
}

/** Who has the pages while the side on screen doesn't, with the way to hand them to a server that is ready. */
@Composable
private fun SideNote(note: String, onUseServer: (() -> Unit)?) {
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        onUseServer?.let { PaperButton(stringResource(R.string.translator_use_server), it) }
    }
}
