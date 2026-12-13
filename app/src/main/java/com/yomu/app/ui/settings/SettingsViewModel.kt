package com.yomu.app.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yomu.app.R
import com.yomu.app.detection.DetectionThresholdStore
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.ModelManager
import com.yomu.app.service.ModelSlotSelection
import com.yomu.app.service.PageRecallStore
import com.yomu.app.service.RecommendedSetup
import com.yomu.app.service.ShowAllModelsStore
import com.yomu.app.service.TranslatorChoice
import com.yomu.app.translation.Translator
import com.yomu.app.translation.TranslatorPick
import com.yomu.app.translation.TranslatorSettingsRow
import com.yomu.app.translation.ReadingDirectionStore
import com.yomu.app.translation.ResourceLimit
import com.yomu.app.translation.TranslationModelSelection
import com.yomu.core.Constants
import com.yomu.core.GenerationBound
import com.yomu.core.ReadingDirectionPreference
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.TranslationPipeline
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val sharedPreferences: SharedPreferences,
    private val modelSelection: TranslationModelSelection,
    private val slotSelection: ModelSlotSelection,
    private val modelManager: ModelManager,
    private val translationPipeline: TranslationPipeline,
    private val translatorChoice: TranslatorChoice,
    private val recommendedSetup: RecommendedSetup
) : ViewModel() {

    private val detectionThresholdStore = DetectionThresholdStore(sharedPreferences)
    private val pageRecallStore = PageRecallStore(sharedPreferences)
    private val readingDirectionStore = ReadingDirectionStore(sharedPreferences)
    private val showAllModelsStore = ShowAllModelsStore(sharedPreferences)
    private val resourceMonitor = ResourceMonitor(context)
    private val appResources = context.resources
    // Held in a field: SharedPreferences keeps listeners weakly. The overlay's reading panel flips recall while this screen may be open (#401).
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == PageRecallStore.KEY) _uiState.update { it.copy(pageRecall = pageRecallStore.load()) }
    }

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()
    private val language = SettingsLanguage(slotSelection, _uiState, { it.withSlots() }, modelManager::isOnMeteredNetwork, ::runDownload)

    init {
        if (sharedPreferences.getString(Constants.PREF_THEME, "system") == "dark") {
            sharedPreferences.edit().putString(Constants.PREF_THEME, "night").apply()
        }
        _uiState.value = SettingsUiState(
            deliverables = ModelType.entries.associateWith(slotSelection::deliverables),
            deviceTotalMemBytes = modelManager.deviceTotalMemBytes(),
            fontSizeScale = sharedPreferences.getFloat(Constants.PREF_FONT_SIZE_SCALE, Constants.DEFAULT_FONT_SIZE_SCALE),
            theme = sharedPreferences.getString(Constants.PREF_THEME, "system") ?: "system",
            detectionThreshold = detectionThresholdStore.load(),
            pageRecall = pageRecallStore.load(),
            readingDirection = readingDirectionStore.load()
        ).withSlots().withRecoveryWarnings()
        // The warnings are held in the state now; forget the bad values so they do not return on every visit.
        if (_uiState.value.run { generationRecoveryWarning ?: modelRecoveryWarning } != null) modelSelection.clearRecovered()
        sharedPreferences.registerOnSharedPreferenceChangeListener(preferenceListener)

        viewModelScope.launch { modelManager.refreshModelList() }
        viewModelScope.launch {
            modelManager.getAllModels().collect { models ->
                slotSelection.commitPending(models.associate { it.id to it.status })
                _uiState.update { it.copy(models = models).withSlots() }
            }
        }
        viewModelScope.launch { slotSelection.progress.collect { progress -> _uiState.update { it.copy(downloads = progress) } } }
    }

    override fun onCleared() = sharedPreferences.unregisterOnSharedPreferenceChangeListener(preferenceListener)

    /** The rows registered translators add to Settings (#534). */
    fun translatorRows(): List<TranslatorSettingsRow> = translatorChoice.settingsRows()

    /** The Translator page turned to the phone: its selected model takes the next page, once it is downloaded (#548). */
    fun usePhone() {
        // Asked of the store, not the state: the model list may not have arrived when the page first opens.
        viewModelScope.launch {
            val status = slotSelection.selectedId(ModelType.LLM)?.let { modelManager.getModel(it)?.status }
            translatorChoice.selectPhone(status, _uiState.value.deviceTotalMemBytes)
            refreshSlots()
        }
    }

    /** The Translator page turned to the server: it takes the next page once set up; the first time waits in [SettingsUiState.translatorConfirm]. */
    fun useServer() = settle(translatorChoice.selectServer())

    /** The Translator page turned to [side], a translator's id: the phone, the server, or a side a translator added (#567). */
    fun useSide(side: String) = when (side) {
        Translator.ON_DEVICE_ID -> usePhone()
        Translator.NETWORK_ID -> useServer()
        else -> {
            translatorChoice.selectRegistered(side)
            refreshSlots()
        }
    }

    fun acceptTranslatorConfirm() {
        val waiting = _uiState.value.translatorConfirm ?: return
        settle(translatorChoice.pick(Translator.NETWORK_ID, waiting.accept))
    }

    fun declineTranslatorConfirm() = _uiState.update { it.copy(translatorConfirm = null) }

    private fun settle(pick: TranslatorPick) = _uiState.update { it.copy(translatorConfirm = pick as? TranslatorPick.Confirm).withSlots() }

    fun setTheme(theme: String) {
        require(theme in listOf("system", "day", "night"))
        sharedPreferences.edit().putString(Constants.PREF_THEME, theme).apply()
        _uiState.value = _uiState.value.copy(theme = theme)
    }

    fun setShowAllModels(on: Boolean) {
        showAllModelsStore.save(on)
        refreshSlots()
    }

    /** Picks a model for [type]'s slot; a translation model picked here is what the phone then translates with. */
    fun pickModel(type: ModelType, id: String) {
        // Off the main thread: committing a translation model waits out any in-flight generation before swapping the
        // native model, which can take up to a batch timeout.
        viewModelScope.launch {
            val status = modelManager.getModel(id)?.status
            val memory = _uiState.value.deviceTotalMemBytes
            val picked = if (type == ModelType.LLM) translatorChoice.pickPhoneModel(id, status, memory) else slotSelection.pick(type, id, status, memory)
            if (!picked) return@launch
            _uiState.update { it.withSlots() }
            if (status != ModelStatus.READY) downloadModel(id)
        }
    }

    /** Values the bounds refuse are dropped by the store; the panel just re-reads what stuck. */
    fun setGeneration(bound: GenerationBound, value: Float) {
        viewModelScope.launch {
            modelSelection.saveGeneration(bound, value)
            _uiState.value = _uiState.value.withGenerationProfile()
        }
    }

    fun resetGeneration() {
        viewModelScope.launch {
            modelSelection.resetGeneration()
            _uiState.value = _uiState.value.withGenerationProfile()
        }
    }

    fun setDetectionThreshold(value: Float) {
        detectionThresholdStore.save(value)
        _uiState.update { it.copy(detectionThreshold = detectionThresholdStore.load()) }
    }

    fun resetDetectionThreshold() {
        detectionThresholdStore.reset()
        _uiState.update { it.copy(detectionThreshold = detectionThresholdStore.load()) }
    }

    fun setTargetLanguage(language: TargetLanguage) { viewModelScope.launch { this@SettingsViewModel.language.setTarget(language) } }

    fun setSourceLanguage(source: SourceLanguage) { viewModelScope.launch { language.setSource(source) } }

    /** "Use recommended for this phone" (#591); a recommended model that isn't downloaded starts downloading. */
    fun useRecommended() {
        viewModelScope.launch {
            recommendedSetup.use(_uiState.value.deviceTotalMemBytes)
            refreshSlots()
            slotSelection.pendingId(ModelType.LLM)?.let(::downloadModel)
        }
    }

    fun acceptLanguageOffer() { viewModelScope.launch { language.acceptTargetOffer() } }

    fun declineLanguageOffer() = language.declineTargetOffer()

    fun acceptSourceLanguageOffer() { viewModelScope.launch { language.acceptSourceOffer() } }

    fun dismissSourceLanguageOffer() = language.dismissSourceOffer()

    fun setPageRecall(enabled: Boolean) {
        pageRecallStore.save(enabled)
        _uiState.update { it.copy(pageRecall = pageRecallStore.load()) }
    }

    fun setReadingDirection(preference: ReadingDirectionPreference) {
        readingDirectionStore.save(preference)
        _uiState.update { it.copy(readingDirection = readingDirectionStore.load()) }
    }

    fun setResourceLimit(limit: ResourceLimit, value: Int) =
        changeResourceLimits(mapOf(limit to value)) { modelSelection.saveResourceLimit(limit, value) }

    fun resetResourceLimits() =
        changeResourceLimits(ResourceLimit.entries.associateWith { it.default }) { modelSelection.resetResourceLimits() }

    /**
     * Refused when it would push the model in use out of the fit budget, so reading keeps working. Like [pickModel],
     * off the main thread: a threads or context change waits out any in-flight generation.
     */
    private fun changeResourceLimits(changes: Map<ResourceLimit, Int>, apply: suspend () -> Unit) {
        viewModelScope.launch {
            val blocker = slotSelection.limitBlocker(changes, _uiState.value.deviceTotalMemBytes)
            if (blocker == null) apply()
            val refusal = blocker?.let { LimitRefusal(appResources.getString(R.string.settings_limit_refusal, it.name)) }
            _uiState.update { it.copy(limitRefusal = refusal).withSlots() }
        }
    }

    fun refreshResources() {
        viewModelScope.launch {
            val readout = withContext(Dispatchers.Default) { resourceMonitor.sample(modelSelection.lastPageDurationMs(), translationPipeline.lastPageTotalMs) }
            _uiState.update { it.copy(resources = readout) }
        }
    }

    private fun storedResourceLimits(): Map<ResourceLimit, Int> =
        ResourceLimit.entries.associateWith(modelSelection::resourceLimit)

    private fun SettingsUiState.withGenerationProfile(): SettingsUiState =
        copy(generation = modelSelection.generationProfile().params, generationDefaults = modelSelection.generationDefaults())

    /**
     * Read once, when Settings opens: the bad values are forgotten straight after, so a later re-read finds nothing
     * and would drop a warning the reader has not reached yet.
     */
    private fun SettingsUiState.withRecoveryWarnings(): SettingsUiState = copy(
        generationRecoveryWarning = recoveryWarning(appResources, modelSelection.generationProfile().recovered.map { it.label }),
        modelRecoveryWarning = recoveryWarning(appResources, listOfNotNull(appResources.getString(R.string.settings_recovered_model).takeIf { modelSelection.storedLlmModelRecovered() }))
    )

    /**
     * Which model sits in each slot — and, with it, the generation profile, because the selected
     * deliverable is what the reader's saved fields lie on top of (ADR-0017). Resolved together so
     * no path that commits a pick can leave the panel showing the previous model's defaults. The
     * resource limits come along, since the recommended setup (#591) depends on both.
     */
    private fun SettingsUiState.withSlots(): SettingsUiState = copy(
        // With the slots, since a download that never completes can return the language to its default.
        sourceLanguage = slotSelection.sourceLanguage(),
        pendingSourceLanguage = slotSelection.chosenSourceLanguage().takeIf { it != slotSelection.sourceLanguage() },
        targetLanguage = slotSelection.targetLanguage(),
        onMeteredNetwork = modelManager.isOnMeteredNetwork(),
        serverModel = translatorChoice.activeServerModel(),
        activeTranslator = translatorChoice.forPage().translator,
        otherTranslator = translatorChoice.activeOtherTranslator(),
        phoneTranslates = translatorChoice.phoneTranslates(),
        selectedIds = ModelType.entries.mapNotNull { type -> slotSelection.selectedId(type)?.let { type to it } }.toMap(),
        pendingIds = ModelType.entries.mapNotNull { type -> slotSelection.pendingId(type)?.let { type to it } }.toMap(),
        resourceLimits = storedResourceLimits(),
        recommendation = recommendedSetup.recommendation(deviceTotalMemBytes, models.associate { it.id to it.status }),
        showAllModels = showAllModelsStore.load()
    ).withGenerationProfile()

    /** Re-reads what a translator's own screen may have changed since this was built, such as which one takes the pages. */
    fun refreshSlots() = _uiState.update { it.withSlots() }

    fun setFontSizeScale(scale: Float) {
        sharedPreferences.edit().putFloat(Constants.PREF_FONT_SIZE_SCALE, scale).apply()
        _uiState.value = _uiState.value.copy(fontSizeScale = scale)
    }

    private suspend fun runDownload(modelId: String): Boolean =
        slotSelection.download(modelId).also { _uiState.update { it.withSlots() } }

    fun downloadModel(modelId: String) { viewModelScope.launch { runDownload(modelId) } }

    fun cancelDownload(modelId: String) {
        slotSelection.cancel(modelId)
        _uiState.update { it.withSlots() }
    }

    fun deleteModel(modelId: String) {
        viewModelScope.launch {
            slotSelection.delete(modelId)
            _uiState.update { it.withSlots() }
        }
    }
}
