package com.yomu.app.ui.home

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yomu.app.db.HistoryDao
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.CrashRecovery
import com.yomu.app.service.ModelManager
import com.yomu.app.service.ModelSlotSelection
import com.yomu.app.service.OverlayService
import com.yomu.app.service.PickerGroup
import com.yomu.app.service.RecommendedSetup
import com.yomu.app.service.ShowAllModelsStore
import com.yomu.app.service.TranslatorChoice
import com.yomu.app.translation.AppDestination
import com.yomu.app.translation.TranslatorPick
import com.yomu.app.translation.TranslatorPickerEntry
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sharedPreferences: SharedPreferences,
    private val modelManager: ModelManager,
    private val historyDao: HistoryDao,
    private val slotSelection: ModelSlotSelection,
    private val translatorChoice: TranslatorChoice,
    private val recommendedSetup: RecommendedSetup,
    private val crashRecovery: CrashRecovery
) : ViewModel() {
    private companion object {
        const val SETUP_COMPLETE = "reading_setup_complete"
    }

    private val showAllModelsStore = ShowAllModelsStore(sharedPreferences)
    private val _uiState = MutableStateFlow(HomeUiState(
        setupComplete = sharedPreferences.getBoolean(SETUP_COMPLETE, false),
        hasRead = sharedPreferences.getBoolean(RecentHistory.HAS_READ, false),
        deliverables = ModelType.entries.associateWith(slotSelection::deliverables),
        fitBudget = slotSelection.fitBudget(modelManager.deviceTotalMemBytes())
    ).withSlots())
    val uiState = _uiState.asStateFlow()
    private var historyJob: Job? = null
    private var countJob: Job? = null
    private val setupDownload = SetupDownload(modelManager, slotSelection, _uiState)
    private val kitNetwork: MeteredNetworkWatch = MeteredNetworkWatch(context.getSystemService(ConnectivityManager::class.java)) { kitDownload.networkChanged(it) }
    private val kitDownload: KitDownloadControl = KitDownloadControl(viewModelScope, _uiState, { if (it) kitNetwork.start() else kitNetwork.stop() }) {
        setupDownload.run().also { done -> if (done) refreshSlots() }
    }
    private val setupLanguage = SetupLanguage(slotSelection, sharedPreferences, _uiState)
    private val homeLanguage = HomeLanguage(slotSelection, _uiState, { it.withSlots() }, modelManager::isOnMeteredNetwork, ::downloadModel)
    private val recentHistory = RecentHistory(historyDao, sharedPreferences, _uiState)
    private val serviceStateReceiver = ServiceStateReceiver(_uiState)

    init {
        _uiState.update { it.copy(setupLanguageChosen = it.setupComplete || setupLanguage.wasChosen()) }
        serviceStateReceiver.register(context)
        viewModelScope.launch {
            try {
                modelManager.refreshModelList()
                modelManager.getAllModels().collect { models ->
                    slotSelection.commitPending(models.associate { it.id to it.status })
                    _uiState.update { it.copy(models = models).withSlots() }
                    _uiState.update { state ->
                        state.copy(
                            setupVisible = state.setupVisible ||
                                (state.modelsLoading && (!state.setupComplete || state.readiness != Readiness.Ready)),
                            modelsLoading = false
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(modelsLoading = false, setupVisible = true, setupError = true) }
            }
        }
        loadRecentHistory()
        refreshEnvironment()
    }

    fun refreshEnvironment() {
        val running = serviceStateReceiver.isRunning(context)
        _uiState.update {
            it.withSlots().copy(
                isServiceRunning = running,
                onMeteredNetwork = modelManager.isOnMeteredNetwork(),
                fitBudget = slotSelection.fitBudget(it.fitBudget.totalMemBytes)
            )
        }
        countJob?.cancel()
        countJob = viewModelScope.launch {
            val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            historyDao.getTranslationCountSince(start)
                .catch { _uiState.update { it.copy(historyError = true) } }
                .collect { count -> _uiState.update { it.copy(pagesTranslatedToday = count) } }
        }
    }

    /** Setup's kit step reports the network's data limit while it is on screen, since it can change without a pause (#637). */
    fun setConnection(connection: Connection) = kitDownload.networkChanged(connection)

    /** The kit download's data-limit pause: Continue spends this connection's data for the rest of the download (#658). */
    fun continueKitOnMeteredData() = kitDownload.continueOnMeteredData()

    /** Re-reads the picks, and readiness with them, which Settings changes while Home is off screen. */
    fun refreshSlots() = _uiState.update { it.withSlots() }

    fun openSetup() = _uiState.update { it.copy(setupVisible = true) }

    fun dismissSetup() = _uiState.update { it.copy(setupVisible = false) }

    /** Setup hands the pages to [translatorId] in place of the phone model, which it then skips; null takes the phone model back. */
    fun setupWith(translatorId: String?) = _uiState.update { it.copy(setupTranslatorId = translatorId) }

    /** Setup's target language, which may change the translator in the kit (#547). */
    fun chooseSetupLanguage(language: TargetLanguage) {
        viewModelScope.launch { setupLanguage.choose(language); refreshSlots() }
    }

    /** Setup's source language, which may change the translator in the kit (ADR-0027). */
    fun chooseSetupSourceLanguage(source: SourceLanguage) {
        viewModelScope.launch { setupLanguage.chooseSource(source); refreshSlots() }
    }

    fun confirmSetupLanguage() = setupLanguage.confirm()

    fun reopenSetupLanguage() = setupLanguage.reopen()

    /** Setup only records the choice; its Download button fetches every slot's choice at once. */
    fun pickSetupModel(type: ModelType, id: String) {
        viewModelScope.launch {
            slotSelection.pick(type, id, modelManager.getModel(id)?.status, _uiState.value.fitBudget.totalMemBytes)
            _uiState.update { it.withSlots() }
        }
    }

    /** Setup's "Use recommended for this phone" (#591): like any setup pick it only records the model; Download fetches it. */
    fun useRecommended() {
        viewModelScope.launch {
            recommendedSetup.use(_uiState.value.fitBudget.totalMemBytes)
            refreshSlots()
        }
    }

    /**
     * Home's quick pick of a phone model, which the phone then translates with. Unlike setup, a model that isn't
     * downloaded starts downloading and takes over when READY.
     */
    fun pickTranslationModel(id: String) {
        viewModelScope.launch {
            val status = modelManager.getModel(id)?.status
            if (!translatorChoice.pickPhoneModel(id, status, _uiState.value.fitBudget.totalMemBytes)) return@launch
            downloadIfPending(id)
        }
    }

    /**
     * A translator's entry from the picker. Returns the screen to open when the translator names one, else null;
     * a pick that asks first waits on the reader in [HomeUiState.translatorConfirm].
     */
    fun pickTranslatorEntry(group: PickerGroup, entry: TranslatorPickerEntry): AppDestination? =
        settle(group.translatorId, translatorChoice.pick(group.translatorId, entry.pick))

    /** The reader agreed to the waiting pick; returns the screen to open when the translator names one, else null. */
    fun acceptTranslatorConfirm(): AppDestination? {
        val waiting = _uiState.value.translatorConfirm ?: return null
        return settle(waiting.translatorId, translatorChoice.pick(waiting.translatorId, waiting.confirm.accept))
    }

    fun declineTranslatorConfirm() = _uiState.update { it.copy(translatorConfirm = null) }

    private fun settle(translatorId: String, pick: TranslatorPick): AppDestination? {
        val confirm = (pick as? TranslatorPick.Confirm)?.let { TranslatorConfirm(translatorId, it) }
        _uiState.update { it.copy(translatorConfirm = confirm).withSlots() }
        return (pick as? TranslatorPick.Open)?.destination
    }

    /** From Home's language sheet, or from the overlay's when its switch needs the model offer (#338). */
    fun chooseLanguage(language: TargetLanguage) { viewModelScope.launch { homeLanguage.chooseTarget(language) } }
    fun acceptLanguageOffer() { viewModelScope.launch { homeLanguage.acceptTargetOffer() } }
    fun declineLanguageOffer() = homeLanguage.declineTargetOffer()

    /** From Home's language sheet, or from the overlay's when its switch needs the source model offer (ADR-0027). */
    fun chooseSourceLanguage(source: SourceLanguage) { viewModelScope.launch { homeLanguage.chooseSource(source) } }
    fun acceptSourceLanguageOffer() { viewModelScope.launch { homeLanguage.acceptSourceOffer() } }
    fun dismissSourceLanguageOffer() = homeLanguage.dismissSourceOffer()

    /** The reader's answer to the crash prompt (#594): accepting picks the smaller model offered, downloading it if needed. */
    fun answerCrashOffer(accept: Boolean) {
        viewModelScope.launch {
            crashRecovery.answer(accept, _uiState.value.fitBudget.totalMemBytes)?.let { downloadIfPending(it) } ?: refreshSlots()
        }
    }

    private suspend fun downloadModel(id: String): Boolean =
        slotSelection.download(id).also { _uiState.update { state -> state.withSlots() } }

    private suspend fun downloadIfPending(id: String) {
        _uiState.update { it.withSlots() }
        if (slotSelection.pendingId(ModelType.LLM) == id) downloadModel(id)
    }

    /** The translator sheet's "Show all models" switch (#593), which Settings reads too. */
    fun setShowAllModels(on: Boolean) {
        showAllModelsStore.save(on)
        _uiState.update { it.withSlots() }
    }

    fun deleteModel(id: String) {
        viewModelScope.launch {
            slotSelection.delete(id)
            _uiState.update { it.withSlots() }
        }
    }

    /** The picks, and readiness with them: whether the phone model is needed follows the translator that takes the pages (#536). */
    private fun HomeUiState.withSlots(): HomeUiState {
        val phoneTranslates = translatorChoice.phoneTranslates()
        val statuses = models.associate { it.id to it.status }
        val recommended = slotSelection.recommendedId(fitBudget.totalMemBytes)
        val chosen = ModelType.entries.associateWith { slotSelection.chosenId(it, recommended, statuses) }
        val selectedOcr = slotSelection.selectedId(ModelType.OCR)
        val ready = resolveReadiness(
            statuses,
            slotSelection.selectedId(ModelType.DETECTION), selectedOcr, slotSelection.selectedId(ModelType.LLM),
            Settings.canDrawOverlays(context), phoneTranslates,
            extraModelIds = listOfNotNull(slotSelection.ocrModelId().takeIf { it != selectedOcr })
        )
        return copy(
            readiness = ready,
            phoneTranslates = phoneTranslates,
            // Losing readiness brings setup back, such as the server's address changing with no phone model.
            setupVisible = setupVisible || (readiness == Readiness.Ready && ready != Readiness.Ready),
            chosenIds = chosen,
            recommendation = recommendedSetup.recommendation(fitBudget.totalMemBytes, statuses, current = chosen[ModelType.LLM]),
            crashOffer = crashRecovery.offer(fitBudget.totalMemBytes, statuses),
            // With the slots, so a switch turned in Settings shows in setup's sheet too.
            showAllModels = showAllModelsStore.load(),
            translationSelectedId = slotSelection.selectedId(ModelType.LLM),
            translationPendingId = slotSelection.pendingId(ModelType.LLM),
            // With the slots, since a download that never completes can return the language to its default.
            sourceLanguage = slotSelection.sourceLanguage(),
            setupSourceLanguage = slotSelection.chosenSourceLanguage(),
            targetLanguage = slotSelection.targetLanguage(),
            setupLanguage = slotSelection.chosenLanguage(),
            // Read from the stored settings, so opening the picker never contacts the server.
            translatorGroups = translatorChoice.pickerGroups(),
            homeAction = translatorChoice.homeAction()
        )
    }

    fun prepareSetup() = kitDownload.start()

    /** Closes setup for good once every step is done; false while one is left. */
    fun completeSetup(): Boolean {
        refreshSlots()
        if (!_uiState.value.setupAllDone) return false
        sharedPreferences.edit().putBoolean(SETUP_COMPLETE, true).apply()
        _uiState.update { it.copy(setupComplete = true, setupVisible = false, setupStarted = false) }
        return true
    }

    fun loadRecentHistory() {
        historyJob?.cancel()
        historyJob = viewModelScope.launch { recentHistory.load() }
    }

    fun clearHistory() { viewModelScope.launch { recentHistory.clear() } }

    fun dismissServiceError() = _uiState.update { it.copy(serviceError = false) }

    fun stopService() = OverlayService.stop(context)

    override fun onCleared() {
        context.unregisterReceiver(serviceStateReceiver)
        kitNetwork.stop()
        super.onCleared()
    }
}
