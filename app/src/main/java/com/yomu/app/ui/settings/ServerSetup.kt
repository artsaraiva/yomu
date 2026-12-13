package com.yomu.app.ui.settings

import android.content.res.Resources
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.ui.theme.PaperButton
import com.yomu.app.ui.theme.PaperRadio
import com.yomu.app.ui.theme.PaperSurface
import com.yomu.app.ui.theme.PaperTextField
import com.yomu.ml.ConnectFailure

/** What the screen says when Connect fails, one message per cause. */
internal fun connectFailureMessage(resources: Resources, failure: ConnectFailure): String = resources.getString(
    when (failure) {
        ConnectFailure.NOT_AN_ADDRESS -> R.string.translator_server_failure_not_an_address
        ConnectFailure.UNREACHABLE -> R.string.translator_server_failure_unreachable
        ConnectFailure.KEY_REJECTED -> R.string.translator_server_failure_key_rejected
        ConnectFailure.HTTPS_REQUIRED -> R.string.translator_server_failure_https_required
        ConnectFailure.SERVER_ERROR -> R.string.translator_server_failure_server_error
    }
)

/** An example the address field shows while empty: an address, not words to translate. */
private const val EXAMPLE_ADDRESS = "http://192.168.1.20:11434"

/** The server's setup on a screen of its own, which first-run setup opens in place of a phone model (#536). */
@Composable
fun ServerSetupScreen(viewModel: ProvidersViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    SettingsPage(stringResource(R.string.translator_server_title), stringResource(R.string.translator_server_subtitle), onBack) {
        ServerSetup(state, viewModel, onPickListed = viewModel::pickModel)
    }
}

/**
 * The address, key, Connect and model of the reader's server (ADR-0023), as setup's screen and the Translator
 * page's server side both show them. [onPickListed] takes a model picked from the server's list; a typed name is
 * only stored, since each keystroke changes it.
 */
@Composable
internal fun ServerSetup(state: ProvidersUiState, viewModel: ProvidersViewModel, onPickListed: (String) -> Unit) {
    ServerPanel(state, viewModel::editAddress, viewModel::editApiKey, { viewModel.connect() })
    (state.connection as? ServerConnection.Connected)?.let { ModelPanel(it.models, state.model, onPickListed, viewModel::pickModel) }
}

@Composable
private fun ServerPanel(state: ProvidersUiState, onAddress: (String) -> Unit, onKey: (String) -> Unit, onConnect: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val error = MaterialTheme.colorScheme.error
    val connecting = state.connection == ServerConnection.Connecting
    val canConnect = state.address.isNotBlank() && !connecting
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    PaperSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PaperTextField(
                state.address, onAddress, stringResource(R.string.translator_server_address), Modifier.fillMaxWidth(),
                placeholder = EXAMPLE_ADDRESS,
                supportingText = stringResource(R.string.translator_server_address_hint),
                // A short screen with the keyboard up has room for about one field (#644): the keyboard moves on to the key.
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)
            )
            PaperTextField(
                state.apiKey, onKey, stringResource(R.string.translator_server_key), Modifier.fillMaxWidth(),
                supportingText = stringResource(R.string.translator_server_key_hint),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                // and connects from there, as Connect would, so it stays in reach under the keyboard. The keyboard goes, so
                // what Connect says and the server's models show.
                keyboardActions = KeyboardActions(onGo = {
                    if (canConnect) {
                        keyboard?.hide()
                        focus.clearFocus()
                        onConnect()
                    }
                })
            )
            PaperButton(
                stringResource(if (connecting) R.string.translator_server_connecting else R.string.translator_server_connect), onConnect, enabled = canConnect
            )
            when (val connection = state.connection) {
                ServerConnection.NotConnected ->
                    Text(stringResource(R.string.translator_server_not_connected), style = MaterialTheme.typography.bodySmall, color = muted)
                ServerConnection.Connecting -> Unit
                is ServerConnection.Connected -> Text(stringResource(R.string.translator_server_connected), style = MaterialTheme.typography.bodyMedium)
                is ServerConnection.Failed ->
                    Text(connectFailureMessage(LocalContext.current.resources, connection.failure), style = MaterialTheme.typography.bodyMedium, color = error)
            }
            if (state.keyNotSaved) Text(stringResource(R.string.translator_server_key_not_saved), style = MaterialTheme.typography.bodyMedium, color = error)
        }
    }
}

/** The server's list to pick from, or a field for the model's name when there's no list to show. */
@Composable
private fun ModelPanel(models: List<String>?, model: String, onPick: (String) -> Unit, onType: (String) -> Unit) {
    PaperSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.translator_server_model), style = MaterialTheme.typography.titleSmall)
            if (models.isNullOrEmpty()) {
                val hint = stringResource(
                    if (models == null) R.string.translator_server_model_hint_unconfirmed else R.string.translator_server_model_hint_unlisted
                )
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PaperTextField(
                    model, onType, stringResource(R.string.translator_server_model_name), Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false)
                )
            } else {
                Column(Modifier.selectableGroup()) {
                    models.forEach { name ->
                        Row(
                            Modifier.fillMaxWidth().selectable(name == model, role = Role.RadioButton, onClick = { onPick(name) }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PaperRadio(selected = name == model)
                            Text(name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}
