package com.yomu.app.translation

import android.content.res.Resources
import com.yomu.app.R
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

    /**
     * The server models from the last Connect, or the typed name when the server keeps no list; the stored model is
     * checked while the network translator is [active]. Until the server is set up, its one entry opens its setup.
     */
    fun pickerEntries(resources: () -> Resources, store: ServerSettingsStore, active: Boolean): List<TranslatorPickerEntry> {
        if (!store.isSetUp()) {
            val strings = resources()
            val name = strings.getString(R.string.translator_network_set_up_entry)
            val summary = strings.getString(R.string.translator_network_set_up_summary)
            return listOf(TranslatorPickerEntry(name, summary, checked = false) { TranslatorPick.Open(SERVER_SETUP) })
        }
        return models(store).map { model -> TranslatorPickerEntry(model, null, active && model == store.model()) { pick(resources(), store, model) } }
    }

    /** While the reader chose the server but it isn't set up, such as after its address changed, Home points to its setup. */
    fun homeAction(resources: () -> Resources, store: ServerSettingsStore, chosen: Boolean): TranslatorHomeAction? =
        if (chosen && !store.isSetUp()) {
            TranslatorHomeAction(resources().getString(R.string.translator_network_set_up_action), SERVER_SETUP)
        } else {
            null
        }

    // A server failure is never retried on the phone (ADR-0023), so each names its cause and what the reader can do;
    // the Translator page it opens has both the server's settings and the phone's models.
    private val failureTexts = mapOf(
        ERROR_SERVER_UNREACHABLE to R.string.translator_network_error_unreachable,
        ERROR_SERVER_KEY_REJECTED to R.string.translator_network_error_key_rejected,
        ERROR_SERVER_MODEL_NOT_FOUND to R.string.translator_network_error_model_not_found,
        ERROR_SERVER_TIMEOUT to R.string.translator_network_error_timeout,
        ERROR_SERVER_HTTPS_REQUIRED to R.string.translator_network_error_https_required,
        ERROR_SERVER_FAILED to R.string.translator_network_error_failed
    )

    fun readerMessage(resources: Resources, code: String): ReaderMessage? = failureTexts[code]?.let { text ->
        ReaderMessage(resources.getString(text), ReaderAction(resources.getString(R.string.translator_network_open_translator), SERVER_SETUP))
    }

    private fun models(store: ServerSettingsStore): List<String> = store.serverModels().orEmpty().ifEmpty { listOf(store.model()) }

    /** Stores [model], unless it is the first server pick: then the reader is asked first, before any page's text leaves the phone. */
    private fun pick(resources: Resources, store: ServerSettingsStore, model: String): TranslatorPick {
        if (!store.isSetUp() || model !in models(store)) return TranslatorPick.Refused
        if (!store.noticeAccepted()) return notice(resources, store, model, store.address())
        store.saveModel(model)
        return TranslatorPick.Select
    }

    // Refused once the address changed, as the reader agreed to send pages to the old one.
    private fun notice(resources: Resources, store: ServerSettingsStore, model: String, address: String) = TranslatorPick.Confirm(
        resources.getString(R.string.translator_network_notice_title),
        resources.getString(R.string.translator_network_notice_text, address),
        resources.getString(R.string.translator_network_notice_confirm)
    ) {
        if (address != store.address()) {
            TranslatorPick.Refused
        } else {
            store.acceptNotice()
            pick(resources, store, model)
        }
    }
}
