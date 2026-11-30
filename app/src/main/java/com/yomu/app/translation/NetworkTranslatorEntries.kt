package com.yomu.app.translation

import com.yomu.core.ERROR_SERVER_FAILED
import com.yomu.core.ERROR_SERVER_HTTPS_REQUIRED
import com.yomu.core.ERROR_SERVER_KEY_REJECTED
import com.yomu.core.ERROR_SERVER_MODEL_NOT_FOUND
import com.yomu.core.ERROR_SERVER_TIMEOUT
import com.yomu.core.ERROR_SERVER_UNREACHABLE

/** The network translator's picker group, Home action and failure messages (ADR-0023, #534), all read from [ServerSettingsStore]. */
internal object NetworkTranslatorEntries {
    /** The server's setup: the Translator page's server side in Settings (#548), a screen of its own in first-run setup. */
    val SERVER_SETUP = AppDestination("settings/translator/server")

    private const val SERVER_SETUP_SUMMARY = "A server you run, or a hosted API you have a key for"

    /**
     * The server models from the last Connect, or the typed name when the server keeps no list; the stored model is
     * checked while the network translator is [active]. Until the server is set up, its one entry opens its setup.
     */
    fun pickerEntries(store: ServerSettingsStore, active: Boolean): List<TranslatorPickerEntry> {
        if (!store.isSetUp()) {
            return listOf(TranslatorPickerEntry("Set up your server", SERVER_SETUP_SUMMARY, checked = false) { TranslatorPick.Open(SERVER_SETUP) })
        }
        return models(store).map { model -> TranslatorPickerEntry(model, null, active && model == store.model()) { pick(store, model) } }
    }

    /** While the reader chose the server but it isn't set up, such as after its address changed, Home points to its setup. */
    fun homeAction(store: ServerSettingsStore, chosen: Boolean): TranslatorHomeAction? =
        TranslatorHomeAction("Set up server", SERVER_SETUP).takeIf { chosen && !store.isSetUp() }

    // A server failure is never retried on the phone (ADR-0023), so each names its cause and what the reader can do;
    // the Translator page it opens has both the server's settings and the phone's models.
    val readerMessages: Map<String, ReaderMessage> = mapOf(
        ERROR_SERVER_UNREACHABLE to "Can't reach your server. Check it, or switch to a phone model.",
        ERROR_SERVER_KEY_REJECTED to "Your server rejected the key. Check the key in Translator.",
        ERROR_SERVER_MODEL_NOT_FOUND to "Your server doesn't have this model. Pick another model in Translator.",
        ERROR_SERVER_TIMEOUT to "Your server took too long. Try again, or switch to a phone model.",
        ERROR_SERVER_HTTPS_REQUIRED to "Your server's address needs https://. Change it in Translator.",
        ERROR_SERVER_FAILED to "Your server couldn't translate the page. Try again, or switch to a phone model."
    ).mapValues { (_, text) -> ReaderMessage(text, ReaderAction("Tap to open Translator", SERVER_SETUP)) }

    private fun models(store: ServerSettingsStore): List<String> = store.serverModels().orEmpty().ifEmpty { listOf(store.model()) }

    /** Stores [model], unless it is the first server pick: then the reader is asked first, before any page's text leaves the phone. */
    private fun pick(store: ServerSettingsStore, model: String): TranslatorPick {
        if (!store.isSetUp() || model !in models(store)) return TranslatorPick.Refused
        if (!store.noticeAccepted()) return notice(store, model, store.address())
        store.saveModel(model)
        return TranslatorPick.Select
    }

    // Refused once the address changed, as the reader agreed to send pages to the old one.
    private fun notice(store: ServerSettingsStore, model: String, address: String) = TranslatorPick.Confirm(
        "Translate on your server?",
        "The text of each page you translate will be sent to $address. The page itself stays on your phone, " +
            "and you can pick a phone model here again at any time.",
        "Send to your server"
    ) {
        if (address != store.address()) {
            TranslatorPick.Refused
        } else {
            store.acceptNotice()
            pick(store, model)
        }
    }
}
