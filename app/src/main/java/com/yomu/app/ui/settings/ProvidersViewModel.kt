package com.yomu.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yomu.app.translation.ApiKeyState
import com.yomu.app.translation.ServerSettingsStore
import com.yomu.ml.ConnectFailure
import com.yomu.ml.ServerModelList
import com.yomu.ml.ServerModels
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the server's setup shows, on the Translator page and in first-run setup. */
data class ProvidersUiState(
    /** The address field, as typed. */
    val address: String,
    /** The key field, as typed; saved only when Connect is tapped. */
    val apiKey: String,
    /** The model picked from the server's list or typed; stored as it changes. */
    val model: String,
    val connection: ServerConnection = ServerConnection.NotConnected,
    /** The Keystore refused to save the key: it works until the app closes, and must then be entered again. */
    val keyNotSaved: Boolean = false
) {
    /** Whether the server could take a page: Connect confirmed the address on screen and a model is set. */
    val ready: Boolean get() = connection is ServerConnection.Connected && model.isNotBlank()
}

/** Where Connect stands for the address on screen. */
sealed interface ServerConnection {
    /** Connect hasn't reached this address. */
    data object NotConnected : ServerConnection

    data object Connecting : ServerConnection

    /**
     * Connect reached the address and confirmed it. [models] is the server's list, empty when it keeps
     * none, or null when the address was confirmed before Connect kept its list.
     */
    data class Connected(val models: List<String>?) : ServerConnection

    /** The latest check failed, even if a previous one confirmed the address. */
    data class Failed(val failure: ConnectFailure) : ServerConnection
}

/**
 * The server's setup, which readies the network translator's server (ADR-0023). Typing changes only
 * the fields; Connect is the one thing that contacts the server.
 */
@HiltViewModel
class ProvidersViewModel @Inject constructor(
    private val store: ServerSettingsStore,
    private val serverModels: ServerModelList
) : ViewModel() {

    // Opening the screen sends nothing. A failed retry takes precedence over an earlier confirmation.
    private val _state = MutableStateFlow(
        ProvidersUiState(
            address = store.address(),
            apiKey = store.apiKey(),
            model = store.model(),
            connection = store.lastFailure()?.let { ServerConnection.Failed(it) }
                ?: if (store.isConfirmed()) ServerConnection.Connected(store.serverModels()) else ServerConnection.NotConnected,
            keyNotSaved = keyHeldForSessionOnly()
        )
    )
    val state: StateFlow<ProvidersUiState> = _state.asStateFlow()

    private var connecting: Job? = null

    /**
     * Keeps [address] as typed and sends nothing. A different address than the saved one drops Connect's
     * confirmation and the model, and stops a Connect still running, so the key only reaches an address
     * Connect confirmed.
     */
    fun editAddress(address: String) {
        val saved = store.address()
        store.saveAddress(address)
        if (store.address() == saved) {
            _state.update { it.copy(address = address) }
            return
        }
        connecting?.cancel()
        _state.update { it.copy(address = address, model = store.model(), connection = ServerConnection.NotConnected) }
    }

    fun editApiKey(key: String) {
        _state.update { it.copy(apiKey = key) }
    }

    /**
     * Saves the address and key on screen, then asks that address for its models, sending the key only
     * when one is set. A server that answers is confirmed, and its list is kept for the model picker on
     * Home. The returned job ends when Connect does.
     */
    fun connect(): Job {
        val address = state.value.address.trim()
        val key = state.value.apiKey.trim()
        store.saveAddress(address)
        // An unchanged key isn't sealed again, so a saved key the Keystore can't open now isn't overwritten.
        if (key != store.apiKey()) store.saveApiKey(key)
        _state.update { it.copy(connection = ServerConnection.Connecting, keyNotSaved = keyHeldForSessionOnly()) }
        return viewModelScope.launch {
            val connection = when (val result = serverModels.fetch(address, key)) {
                is ServerModels.Listed -> {
                    // Refused when the address changed while Connect ran: the list is the old address's.
                    if (store.confirm(address)) store.saveServerModels(result.names)
                    // A model the server no longer lists would fail every page; the reader picks again.
                    if (store.model() !in result.names) store.saveModel("")
                    ServerConnection.Connected(result.names)
                }
                ServerModels.Unlisted -> {
                    if (store.confirm(address)) store.saveServerModels(emptyList())
                    ServerConnection.Connected(emptyList())
                }
                is ServerModels.Failed -> {
                    store.recordFailure(address, result.failure)
                    ServerConnection.Failed(result.failure)
                }
            }
            _state.update { it.copy(connection = connection, model = store.model()) }
        }.also { connecting = it }
    }

    // A saved key the Keystore can't open now reads back empty: nothing is held, so nothing is lost on closing.
    private fun keyHeldForSessionOnly(): Boolean = store.apiKeyState() == ApiKeyState.NOT_SAVED && store.apiKey().isNotEmpty()

    /** Stores [model], picked from the server's list or typed. */
    fun pickModel(model: String) {
        store.saveModel(model)
        _state.update { it.copy(model = model) }
    }
}
