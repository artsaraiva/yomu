package com.yomu.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import com.yomu.app.MainActivity
import com.yomu.app.R
import com.yomu.app.ui.AppLocale
import com.yomu.app.capture.ScreenCaptureManager
import com.yomu.app.detection.DetectionThresholdStore
import com.yomu.app.overlay.CardAction
import com.yomu.app.overlay.cardActions
import com.yomu.app.overlay.DisplayProbe
import com.yomu.app.overlay.OverlayAutoModeSwitch
import com.yomu.app.overlay.FloatingButtonView
import com.yomu.app.overlay.FloatingButtonOverlay
import com.yomu.app.overlay.HideableWindows
import com.yomu.app.overlay.KeptBoxMarker
import com.yomu.app.overlay.OverlayBounds
import com.yomu.app.overlay.OverlayBubbleState
import com.yomu.app.overlay.OverlayBubblesFoundChoice
import com.yomu.app.overlay.OverlayCoordinateMapper
import com.yomu.app.overlay.OverlayLanguageSwitch
import com.yomu.app.overlay.OverlayRecallSwitch
import com.yomu.app.overlay.ReadingPanel
import com.yomu.app.overlay.RegionBox
import com.yomu.app.overlay.RegionBoxLayer
import com.yomu.app.overlay.TranslationRenderOverlay
import com.yomu.app.overlay.CardLearning
import com.yomu.app.overlay.TranslationStatusOverlay
import com.yomu.app.overlay.boundsOnScreen
import com.yomu.app.overlay.stageMessage
import com.yomu.app.overlay.stageStep
import com.yomu.app.db.SavedWordDao
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.ResourceLimitsStore
import com.yomu.app.translation.NameGlossaryStore
import com.yomu.app.translation.ReadingDirectionStore
import com.yomu.app.translation.SourceLanguageStore
import com.yomu.app.translation.TargetLanguageStore
import com.yomu.app.translation.TranslationModelSelection
import com.yomu.app.translation.AppDestination
import com.yomu.app.translation.PageActionOutcome
import com.yomu.app.translation.ReaderAction
import com.yomu.app.translation.TranslatorPageAction
import com.yomu.app.translation.Translator
import com.yomu.core.Constants
import com.yomu.core.GenerationParams
import com.yomu.core.GlossaryEntry
import com.yomu.core.ReadingDirection
import com.yomu.core.RuntimeLimits
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.core.learning.WordBreakdown
import com.yomu.core.toFileSizeString
import com.yomu.pipeline.ModelPaths
import com.yomu.pipeline.OcrModelSpec
import com.yomu.pipeline.PipelineResult
import com.yomu.pipeline.TranslationPipeline
import com.yomu.pipeline.typesetting.TypesetBubble
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.inject.Inject
import kotlin.coroutines.resume

@AndroidEntryPoint
class OverlayService : Service() {

    @Inject lateinit var screenCaptureManager: ScreenCaptureManager
    @Inject lateinit var translationPipeline: TranslationPipeline
    @Inject lateinit var sharedPreferences: SharedPreferences
    @Inject lateinit var sessionManager: SessionManager
    @Inject lateinit var modelManager: ModelManager
    @Inject lateinit var readingSelection: ReadingModelSelection
    @Inject lateinit var slotSelection: ModelSlotSelection
    @Inject lateinit var translationSelection: TranslationModelSelection
    @Inject lateinit var translatorChoice: TranslatorChoice
    @Inject lateinit var sourceLanguageStore: SourceLanguageStore
    @Inject lateinit var readingDirectionStore: ReadingDirectionStore
    @Inject lateinit var yomuScreens: YomuScreens
    @Inject lateinit var wordBreakdown: WordBreakdown
    @Inject lateinit var savedWordDao: SavedWordDao
    @Inject internal lateinit var boundCardActions: Set<@JvmSuppressWildcards CardAction>

    private var readingModelFiles: List<File> = emptyList()
    private val pageRecall = PageRecall()
    @Volatile private var lastPage: PageRecord? = null
        set(value) {
            field = value
            mainScope.launch { readingPanel?.refreshAvailability() }
        }

    private lateinit var windowManager: WindowManager
    /** Where every overlay that belongs on the manga page puts its windows, so one switch takes them all off the screen (#617). */
    private lateinit var pageWindows: HideableWindows
    private lateinit var floatingButtonOverlay: FloatingButtonOverlay
    private lateinit var displayProbe: DisplayProbe
    private lateinit var translationRenderOverlay: TranslationRenderOverlay
    /** Takes the drawn page off the screen while auto mode, off, finds another page under it, and back on (#651). */
    private lateinit var pageAside: HideableWindows
    private var floatingButton: FloatingButtonView? = null
    private lateinit var statusOverlay: TranslationStatusOverlay
    private lateinit var regionBoxLayer: RegionBoxLayer
    private lateinit var keptBoxMarker: KeptBoxMarker
    /**
     * The box every page reads while the reader keeps one (#582), in capture pixels, or null while pages read the whole
     * screen. Set and cleared on the main thread; a page reads it once, when it starts.
     */
    @Volatile private var keptBox: RectF? = null
    /** Takes the box-edit hint off the status line once its time is up; the page that showed it has ended by then. */
    private var hintJob: Job? = null
    private var readingPanel: ReadingPanel? = null
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { preferences, key ->
        when (key) {
            Constants.PREF_THEME -> updateOverlayAppearance()
            Constants.PREF_FONT_SIZE_SCALE -> translationPipeline.fontSizeScale = preferences.getFloat(
                key,
                Constants.DEFAULT_FONT_SIZE_SCALE
            )
            DetectionThresholdStore.KEY -> translationPipeline.confidenceThreshold = DetectionThresholdStore(preferences).load()
            PageRecallStore.KEY -> pageRecall.enabled = PageRecallStore(preferences).load()
            AutoModeStore.KEY -> applyAutoMode()
            Constants.PREF_SOURCE_LANGUAGE -> {
                clearDrawnPage()
                languageSwitch.update()
                syncOcr(sourceLanguageStore.load())
            }
        }
    }

    private var buttonPositionX: Int = 0
    private var buttonPositionY: Int = 0

    private var translationJob: Job? = null
    private var ocrSwapJob: Job? = null
    private var requestedOcrSource: SourceLanguage? = null
    @Volatile private var downloadedModels: Set<String> = emptySet()

    private val autoModeStore by lazy { AutoModeStore(sharedPreferences) }
    private val boxEditHintStore by lazy { BoxEditHintStore(sharedPreferences) }

    private val autoMode by lazy {
        AutoMode(
            mainScope,
            screenIsBare = ::screenIsBare,
            fingerprint = ::fingerprintNewestFrame,
            translate = {
                Log.i(TAG, "Auto mode translates a new page")
                startTranslation(byAutoMode = true)
            },
            underDrawnPage = ::fingerprintUnderDrawnPage,
            clearDrawnPage = {
                Log.i(TAG, "Auto mode clears a page drawn over another")
                translationRenderOverlay.dismissPage()
                pageAside.hidden = false
            },
            setAsideDrawnPage = { aside ->
                if (aside != pageAside.hidden) {
                    Log.i(TAG, if (aside) "Sets aside a page drawn over another" else "Puts back a page set aside")
                }
                pageAside.hidden = aside
            }
        )
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    companion object {
        private const val TAG = "OverlayService"
        const val ACTION_SERVICE_STARTED = "com.yomu.app.SERVICE_STARTED"
        const val ACTION_SERVICE_STOPPED = "com.yomu.app.SERVICE_STOPPED"
        const val ACTION_SERVICE_START_FAILED = "com.yomu.app.SERVICE_START_FAILED"
        const val EXTRA_MEDIA_PROJECTION_DATA = "media_projection_data"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_FAILURE_REASON = "failure_reason"
        private const val RELEASE_WAIT_MS = 2_000L
        private const val NOTICE_MS = 1_500L
        /** A failure names its cause and what to do, a sentence too long to read in [NOTICE_MS]. */
        private const val FAILURE_NOTICE_MS = 4_000L
        /** The hint that a kept box can be adjusted is a sentence too, under whatever else the line says (#608). */
        private const val HINT_NOTICE_MS = 4_000L
        private const val NANOS_PER_MICRO = 1_000L

        fun start(context: Context) {
            val intent = Intent(context, OverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, OverlayService::class.java))
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        // Reading starts from Home, so the overlays begin hidden and show once the reader is on the manga.
        pageWindows = HideableWindows(windowManager).apply { hidden = yomuScreens.inFront }
        yomuScreens.onChange = ::yomuScreenChanged
        floatingButtonOverlay = FloatingButtonOverlay(this, pageWindows)
        displayProbe = DisplayProbe(this, windowManager) { size ->
            // A page captured before the turn has the old screen's shape, so its bubbles would land in the wrong places,
            // and a kept box no longer covers the part of the screen it was drawn over.
            if (screenCaptureManager.resizeTo(size)) {
                cancelTranslation()
                letGoOfKeptBox()
            }
        }
        pageAside = HideableWindows(pageWindows)
        // Read as each card opens, so a flip in Settings reaches the next card with no listener.
        val learning = CardLearning({ LearningModeStore(sharedPreferences).load() }, wordBreakdown, mainScope, savedWords = savedWordDao)
        translationRenderOverlay = TranslationRenderOverlay(
            this, pageAside, { term, rendering -> NameGlossaryStore(sharedPreferences).save(term, rendering) }, learning, cardActions(boundCardActions),
            onCardShown = floatingButtonOverlay::setHidden, displaySize = displayProbe::size
        )
        statusOverlay = TranslationStatusOverlay(this, pageWindows)
        regionBoxLayer = RegionBoxLayer(this, pageWindows)
        keptBoxMarker = KeptBoxMarker(
            this, pageWindows, statusBarHeight = ::statusBarHeight, keepOnTop = floatingButtonOverlay::bringToFront, onRemove = ::letGoOfKeptBox
        )
        sharedPreferences.registerOnSharedPreferenceChangeListener(preferenceListener)
        createNotificationChannel()
        val detectionFiles = modelManager.modelFiles(readingSelection.selected(ModelType.DETECTION))
        val ocrFiles = modelManager.modelFiles(readingSelection.selected(ModelType.OCR))
        readingModelFiles = detectionFiles + ocrFiles
        translationPipeline.modelPaths = ModelPaths(
            bubbleDetectionPath = detectionFiles[0].absolutePath,
            ocr = OcrModelSpec.Hayai(
                ocrFiles[0].absolutePath,
                ocrFiles[1].absolutePath,
                ocrFiles[2].absolutePath,
                ocrFiles[3].absolutePath
            )
        )
        scope.launch {
            modelManager.getAllModels().collect { models ->
                downloadedModels = models.filter { it.status == ModelStatus.READY }.map { it.id }.toSet()
            }
        }
        syncOcr(sourceLanguageStore.load())
        translationPipeline.fontSizeScale = sharedPreferences.getFloat(
            Constants.PREF_FONT_SIZE_SCALE,
            Constants.DEFAULT_FONT_SIZE_SCALE
        )
        translationPipeline.confidenceThreshold = DetectionThresholdStore(sharedPreferences).load()
        pageRecall.enabled = PageRecallStore(sharedPreferences).load()
        autoMode.on = autoModeStore.load()
        screenCaptureManager.onFrame = autoMode::onFrame
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            notifyStartFailed("Overlay permission missing")
            stopSelf()
            return START_NOT_STICKY
        }

        showReadingNotification()

        val data = intent?.getParcelableExtra<Intent>(EXTRA_MEDIA_PROJECTION_DATA)
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, -1) ?: -1
        if (data == null || resultCode != android.app.Activity.RESULT_OK) {
            notifyStartFailed("MediaProjection consent missing")
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = manager.getMediaProjection(resultCode, data)
        if (projection == null) {
            notifyStartFailed("MediaProjection initialization failed")
            stopSelf()
            return START_NOT_STICKY
        }

        // A button left after sharing ends would fail every tap; with the service gone, Home reads "Reading is OFF" (#353).
        screenCaptureManager.startProjection(projection) {
            Log.i(TAG, "Screen sharing ended; stopping")
            stopSelf()
        }
        displayProbe.attach()

        showFloatingButton()
        sendBroadcast(Intent(ACTION_SERVICE_STARTED).setPackage(packageName))
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        removeReadingPanel()
        floatingButtonOverlay.keepInBounds()
        updateOverlayAppearance()
    }

    /**
     * Takes everything that belongs on the manga page off Yomu's own screens, where it would cover what the reader came
     * back for, and puts it back as it was once they leave (#617): the floating button, a kept box's frame and "×", a
     * drawn page, the status line and the box layer. Work in flight goes on, and what it draws meanwhile shows on their
     * return. The reading panel closes instead, as it does on a turn of the screen: its controls are all in the app now
     * in front.
     */
    private fun yomuScreenChanged(inFront: Boolean) {
        if (inFront) removeReadingPanel()
        pageWindows.hidden = inFront
    }

    private fun updateOverlayAppearance() {
        floatingButton?.updateAppearance()
        readingPanel?.updateAppearance()
        statusOverlay.updateAppearance()
        keptBoxMarker.updateAppearance()
    }

    /** Cancels translation, clears session page recall and the last page, and releases overlays, capture, and pipeline resources. */
    override fun onDestroy() {
        sharedPreferences.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        yomuScreens.onChange = null
        screenCaptureManager.onFrame = null
        autoMode.on = false
        translationJob?.let { job ->
            // The models are freed below: let an in-flight native call take the abort first (#76).
            job.cancel()
            runBlocking { withTimeoutOrNull(RELEASE_WAIT_MS) { job.join() } }
        }
        ocrSwapJob?.let { job ->
            job.cancel()
            runBlocking { withTimeoutOrNull(RELEASE_WAIT_MS) { job.join() } }
        }
        pageRecall.clear()
        lastPage = null
        removeReadingPanel()
        regionBoxLayer.remove()
        letGoOfKeptBox()
        removeFloatingButton()
        translationRenderOverlay.remove()
        statusOverlay.remove()
        displayProbe.detach()
        screenCaptureManager.stopProjection()
        translationPipeline.release()
        translationPipeline.close()
        scope.cancel()
        mainScope.cancel()
        sendBroadcast(Intent(ACTION_SERVICE_STOPPED).setPackage(packageName))
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                Constants.OVERLAY_CHANNEL_ID,
                getString(R.string.service_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.service_notification_channel_description)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    /** Shows the reading notification, or updates it: startForeground needs no notification permission, which Yomu doesn't ask for. */
    private fun showReadingNotification() {
        val notification = createNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                Constants.OVERLAY_NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(Constants.OVERLAY_NOTIFICATION_ID, notification)
        }
    }

    private fun createNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, Constants.OVERLAY_CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setContentTitle(getString(R.string.service_notification_title))
            .setContentText(
                getString(if (autoModeStore.load()) R.string.service_notification_auto_mode_on else R.string.service_notification_reading_on)
            )
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setOngoing(true)
            .build()
    }

    private fun showFloatingButton() {
        val savedX = sharedPreferences.getInt(Constants.PREF_BUTTON_POSITION_X, 0)
        val savedY = sharedPreferences.getInt(Constants.PREF_BUTTON_POSITION_Y, 200)
        buttonPositionX = savedX
        buttonPositionY = savedY
        floatingButton = floatingButtonOverlay.show(
            initialX = savedX,
            initialY = savedY,
            onTap = {
                if (floatingButton?.currentState == FloatingButtonView.State.TRANSLATING) {
                    cancelTranslation()
                } else {
                    clearForButton()
                    startTranslation()
                }
            },
            onDragEnd = { x, y -> persistButtonPosition(x, y) },
            onLongPress = {
                clearForButton()
                showReadingPanel()
            },
            onPress = ::clearForButton,
            onDoubleTap = {
                clearForButton()
                editKeptBox()
            },
            // A tap that stops a page must not wait.
            awaitsDoubleTap = { keptBox != null && translationJob?.isActive != true }
        )
        floatingButton?.setAutoMode(autoModeStore.load())
    }

    /**
     * Clears what a gesture on the floating button must not act over: the reading panel and a finished page (#609). The
     * button sits above a drawn page, so every gesture reaches it; its press closes the page a frame or more before a
     * tap captures the screen, then the gesture does what it does on a bare screen. A tap reads the next page or the
     * kept box, a double-tap opens the kept box, a hold opens the reading panel and a drag moves the button. An
     * accessibility service sends no press, so each action clears again.
     */
    private fun clearForButton() {
        removeReadingPanel()
        translationRenderOverlay.dismissPage()
    }

    private fun removeFloatingButton() {
        floatingButtonOverlay.remove()
        floatingButton = null
    }

    private val languageSwitch by lazy {
        OverlayLanguageSwitch(
            context = this,
            targetLanguage = slotSelection::targetLanguage,
            unavailable = { slotSelection.languageUnavailable(resources, it, modelManager.deviceTotalMemBytes()) },
            onChosen = ::chooseLanguage,
            sourceLanguage = sourceLanguageStore::load,
            sourceUnavailable = { slotSelection.sourceLanguageUnavailable(resources, it, modelManager.deviceTotalMemBytes()) },
            sourceHint = { sourceOcrHint(resources, it, downloadedModels) },
            onSourceChosen = ::chooseSourceLanguage
        )
    }

    // The preference listener turns the recall off, so the panel's switch forgets pages exactly as the Settings one does.
    private val recallSwitch by lazy { OverlayRecallSwitch(this) { PageRecallStore(sharedPreferences).save(it) } }

    // Likewise the listener applies auto mode, whichever switch the reader flips.
    private val autoModeSwitch by lazy {
        OverlayAutoModeSwitch(this, translatesOnServer = { translatorChoice.forPage().translator == Translator.NETWORK_ID }) {
            autoModeStore.save(it)
        }
    }

    private val bubblesFoundChoice by lazy { OverlayBubblesFoundChoice(this) { DetectionThresholdStore(sharedPreferences).save(it) } }

    /** Applies the stored auto mode switch to the watcher, the floating button's mark, the panel and the notification. */
    private fun applyAutoMode() {
        val on = autoModeStore.load()
        autoMode.on = on
        floatingButton?.setAutoMode(on)
        autoModeSwitch.update(on)
        if (screenCaptureManager.isProjectionActive) showReadingNotification()
    }

    /**
     * True while nothing of Yomu's but the floating button, the status line and a kept box's frame and "×" is drawn, no
     * box is being drawn and no Yomu screen is in front, so a settled frame shows only the reader's own app (#573, #575,
     * #582).
     */
    private fun screenIsBare(): Boolean = !translationRenderOverlay.isShowing && nothingButAPageDrawn()

    /** True while a drawn page, if any, is all of Yomu's that covers the screen beyond what a bare screen shows. */
    private fun nothingButAPageDrawn(): Boolean = readingPanel?.isShowing != true && !regionBoxLayer.isShowing &&
        translationJob?.isActive != true && !yomuScreens.inFront

    /**
     * Fingerprints the frame in front as [fingerprintNewestFrame] does, leaving out what a finished page paints over
     * it, so auto mode, on or off, can tell that the page under a drawn one has changed (#613, #651), even while the
     * page is set aside. Null while no finished page is all that covers the screen.
     */
    private fun fingerprintUnderDrawnPage(): PageFingerprint? {
        if (!nothingButAPageDrawn()) return null
        val painted = translationRenderOverlay.finishedPagePaint ?: return null
        val within = keptBox?.toBounds()
        return screenCaptureManager.readNewest { PageFingerprint.of(it, ignoredRegions(it.width) + painted, within) }
    }

    /**
     * Fingerprints the frame in front where it lies, on the main thread, as auto mode checks each settled screen: only
     * the kept box while one is kept, so a page turns on what the box shows (#582).
     */
    private fun fingerprintNewestFrame(): PageFingerprint? {
        val start = System.nanoTime()
        val within = keptBox?.toBounds()
        return screenCaptureManager.readNewest { PageFingerprint.of(it, ignoredRegions(it.width), within) }
            .also { Log.d(TAG, "Settled check us=${(System.nanoTime() - start) / NANOS_PER_MICRO}") }
    }

    private fun showReadingPanel() {
        val panel = readingPanel ?: ReadingPanel(
            context = this,
            windowManager = pageWindows,
            modelName = ::translationModelName,
            languageSwitch = languageSwitch,
            recallSwitch = recallSwitch,
            autoModeSwitch = autoModeSwitch,
            bubblesFoundChoice = bubblesFoundChoice,
            onFontSizeChanged = { scale ->
                sharedPreferences.edit().putFloat(Constants.PREF_FONT_SIZE_SCALE, scale).apply()
            },
            hasLastPage = { lastPage != null },
            isTranslating = { translationJob?.isActive == true },
            onTranslateAgainRequested = { startTranslation(recall = false) },
            onRegionRequested = ::startRegion,
            hasKeptBox = { keptBox != null },
            onLetGoRequested = ::letGoOfKeptBox,
            onAdjustRequested = ::editKeptBox,
            onReportRequested = ::reportLastPage,
            onOpenAppRequested = ::openApp,
            onStopRequested = { stopSelf() },
            // The layer that takes each tap beside the panel lies below a kept box's "×", so the "×" goes while it is up (#627).
            blockTouchesBelow = { onRelease ->
                keptBoxMarker.offersRemove = false
                floatingButtonOverlay.blockTouchesBelow(onRelease)
            },
            unblockTouchesBelow = {
                floatingButtonOverlay.unblockTouchesBelow()
                keptBoxMarker.offersRemove = true
            },
            pageAction = translatorChoice::pageAction,
            onPageActionRequested = ::runPageAction
        ).also { readingPanel = it }
        // The app can change any of these while the service runs, so re-read them on every long-press.
        panel.updateFontSizeScale(
            sharedPreferences.getFloat(Constants.PREF_FONT_SIZE_SCALE, Constants.DEFAULT_FONT_SIZE_SCALE)
        )
        bubblesFoundChoice.update(DetectionThresholdStore(sharedPreferences).load())
        recallSwitch.update(PageRecallStore(sharedPreferences).load())
        autoModeSwitch.update(autoModeStore.load())
        panel.show(buttonPositionX)
    }

    /** Sets [language], or opens the app to offer the model it needs when the one in use writes English only (#338). */
    private fun chooseLanguage(language: TargetLanguage) {
        // On the main thread, like the app's screens, since the slot selection's pending picks are not shared across threads.
        scope.launch(Dispatchers.Main) {
            if (slotSelection.switchLanguage(language) is LanguageSwitch.Offer) {
                removeReadingPanel()
                openApp(language = language)
            } else {
                clearDrawnPage()
                languageSwitch.update()
            }
        }
    }

    /** Sets [source], or opens the app to offer a compatible model when the one in use cannot read [source] (#679). */
    private fun chooseSourceLanguage(source: SourceLanguage) {
        // On the main thread, like the app's screens, since the slot selection's pending picks are not shared across threads.
        scope.launch(Dispatchers.Main) {
            applySourceChoice(
                source = source,
                switchSource = slotSelection::switchSourceLanguage,
                saveSource = sourceLanguageStore::save,
                clearDrawnPage = ::clearDrawnPage,
                updateSwitch = languageSwitch::update,
                openOffer = {
                    removeReadingPanel()
                    openApp(sourceLanguage = it)
                },
                onSourceReady = ::syncOcr
            )
        }
    }

    /** Hot-swaps the pipeline's OCR reader to match [source] under the pipeline mutex (#687). */
    private fun syncOcr(source: SourceLanguage) {
        if (ocrSwapJob?.isActive == true && requestedOcrSource == source) return
        requestedOcrSource = source
        ocrSwapJob?.cancel()
        ocrSwapJob = scope.launch {
            val spec = modelManager.ocrSpecFor(source) ?: return@launch
            Log.i(TAG, "Sync OCR source=$source spec=${spec.javaClass.simpleName}")
            translationPipeline.ensureOcr(spec)
        }
    }

    private fun clearDrawnPage() {
        translationRenderOverlay.dismissPage()
        pageAside.hidden = false
    }

    private fun openApp(
        language: TargetLanguage? = null,
        sourceLanguage: SourceLanguage? = null,
        destination: AppDestination? = null
    ) {
        startActivity(openAppIntent(this, language, sourceLanguage, destination))
    }

    /** Tapping a status line with [action] opens its screen in the app. */
    private fun tapAction(action: ReaderAction?): (() -> Unit)? = action?.let {
        {
            statusOverlay.remove()
            openApp(destination = it.destination)
        }
    }

    /**
     * Runs a translator's [action] on the page on screen (#670): the status line shows its label while it runs, then
     * what it says, for [FAILURE_NOTICE_MS] since it may be a sentence, or the app opens where it points.
     */
    private fun runPageAction(action: TranslatorPageAction) {
        dismissHint()
        val record = lastPage ?: return
        scope.launch {
            withContext(Dispatchers.Main) { statusOverlay.showOrUpdate(getString(R.string.service_page_action_running, action.label)) }
            val outcome = try {
                action.run(onScreenPage(record.page))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Page action failed ${e.javaClass.simpleName}")
                PageActionOutcome.Say(getString(R.string.service_page_action_failed, action.label))
            }
            withContext(Dispatchers.Main) {
                when (outcome) {
                    is PageActionOutcome.Say -> {
                        statusOverlay.showOrUpdate(statusLine(outcome), tapAction(outcome.action))
                        delay(FAILURE_NOTICE_MS)
                        statusOverlay.remove()
                    }
                    is PageActionOutcome.Open -> {
                        statusOverlay.remove()
                        openApp(destination = outcome.destination)
                    }
                }
            }
        }
    }

    /** Shares the last page's report through the share sheet; writing it stays off the main thread. */
    private fun reportLastPage() {
        dismissHint()
        val record = lastPage ?: return
        scope.launch {
            val share = runCatching { pageReportShareIntent(record) }
                .onFailure { Log.e(TAG, "Page report failed", it) }
                .getOrNull()
            withContext(Dispatchers.Main) {
                if (share != null) {
                    startActivity(share)
                } else {
                    statusOverlay.showOrUpdate(getString(R.string.service_page_report_failed))
                    delay(1500)
                    statusOverlay.remove()
                }
            }
        }
    }

    /** The translator, or its model, that takes the next page, read once as [pageSettings] reads it. */
    private fun translationModelName(): String = translatorChoice.modelName(translatorChoice.forPage()) ?: getString(R.string.service_no_model_selected)

    private fun removeReadingPanel() {
        readingPanel?.remove()
        readingPanel = null
    }

    private fun cancelTranslation() {
        translationJob?.cancel()
        regionBoxLayer.remove()
        dropDrawnPage()
        floatingButtonOverlay.hideProgress()
        statusOverlay.remove()
        floatingButton?.setState(FloatingButtonView.State.IDLE)
    }

    /**
     * Starts a capture unless a translation is active, streams previews to the main thread, and saves successful results.
     * A page already translated this session with the same settings is shown at once, with no pipeline run or history row,
     * unless [recall] is false: "Translate again" (#402) runs the pipeline, and its result replaces the remembered page.
     * Late preview updates are ignored after cancellation so they cannot restore a cleared overlay. A page started
     * [byAutoMode] is the newest frame, since the screen has just settled on it. While a box is kept, every page reads
     * only that box, as a region does, and never reaches page recall (#582).
     */
    private fun startTranslation(recall: Boolean = true, byAutoMode: Boolean = false) {
        // A cancelled job is no longer active; the new one queues behind it on the pipeline's lock.
        if (translationJob?.isActive == true) return
        removeReadingPanel()
        floatingButton?.setState(FloatingButtonView.State.TRANSLATING)

        launchTranslation { job ->
            // A failed page switches auto mode off, so it says so whenever the page began with it on.
            val autoModeOn = autoModeStore.load()
            val page = captureToTranslate(job, autoModeOn, byAutoMode) ?: return@launchTranslation
            val (bitmap, ignored, fingerprint) = page
            val kept = keptBox
            autoMode.started(watchedFingerprint(page, kept))
            // A page that ends without a result must not leave the one before it to be reported.
            lastPage = null

            val settings = pageSettings()
            val recallBegunAt = pageRecall.timesTurnedOff
            if (kept != null) {
                Log.i(TAG, "Kept box=$kept byAutoMode=$byAutoMode")
                translateCaptured(job, page, settings, autoModeOn, byAutoMode, recallBegunAt, region = kept)
                return@launchTranslation
            }
            val recalled = if (recall) pageRecall.recall(fingerprint, settings) else null
            Log.i(TAG, "Page recall hit=${recalled != null} ignored=$ignored")
            recalled?.let { page ->
                lastPage = PageRecord(bitmap, fingerprint, page, settings, recalled = true)
                withContext(Dispatchers.Main) {
                    // Idle before the notice: a recall is instant, so a spinning button would read as a stall.
                    floatingButton?.setState(FloatingButtonView.State.IDLE)
                    val notices = listOfNotNull(getString(R.string.service_already_translated), page.translationResult.untranslatedNotice(resources))
                    showFinishedPage(page, notices.joinToString(" · "))
                }
                return@launchTranslation
            }
            translateCaptured(job, page, settings, autoModeOn, byAutoMode, recallBegunAt)
        }
    }

    /**
     * Box mode (#575): after the checks a tap runs, freezes a fresh frame, with the panel gone from it, then shows the box
     * layer over it. A box big enough is translated from that frame: joined to the last page when the frame shows that
     * page's screen under its settings (#579), else as a page of its own. A smaller one, a tap included, or a cancel ends
     * box mode with nothing kept and nothing said. The floating button stays idle until the box is drawn. A box drawn
     * is kept: every later page reads only it until the reader lets it go (#582). Until the reader has opened a box for an
     * edit, each box drawn ends on the hint that it can be moved and resized (#608).
     */
    private fun startRegion() {
        if (translationJob?.isActive == true) return
        removeReadingPanel()
        launchTranslation { job ->
            val autoModeOn = autoModeStore.load()
            val page = captureToTranslate(job, autoModeOn, byAutoMode = false) ?: return@launchTranslation
            val box = drawnBox(page.bitmap) ?: return@launchTranslation
            val settings = pageSettings()
            val joinedTo = lastPage?.takeIf { joinsLastPage(page.fingerprint, settings, it) }
            Log.i(TAG, "Region box=$box joins=${joinedTo != null}")
            keepAndRead(job, page, box, settings, autoModeOn, joinedTo, editHint = boxEditHintStore.due())
        }
    }

    /**
     * Opens the kept box for an edit (#605): after the checks a tap runs, freezes a fresh frame with the box's frame and
     * "×" gone from it, since the box may move over where they were, then shows the box layer over it with the box to
     * move and resize. A box the reader changed is kept from then on and read from that frame at once, as a page of its own.
     * An edit that changed nothing or that the system cancelled, or a capture that failed, keeps the box as it was.
     */
    private fun editKeptBox() {
        val kept = keptBox ?: return
        if (translationJob?.isActive == true) return
        removeReadingPanel()
        keptBoxMarker.hide()
        launchTranslation { job ->
            val autoModeOn = autoModeStore.load()
            val page = captureToTranslate(job, autoModeOn, byAutoMode = false)
            // The reader has found the edit once the box layer opens, whatever they then do with it (#608).
            if (page != null) boxEditHintStore.editOpened()
            val edited = page?.let { editedBox(it.bitmap, kept) }?.takeIf { it != kept }
            if (page == null || edited == null) {
                withContext(Dispatchers.Main) { keptBoxMarker.reveal() }
                return@launchTranslation
            }
            Log.i(TAG, "Edited box=$edited was=$kept")
            // The page drawn before the edit read the old box; this one replaces it rather than joining it.
            keepAndRead(job, page, edited, pageSettings(), autoModeOn, joinedTo = null, editHint = false)
        }
    }

    /**
     * Keeps [box], drawn or edited over [page], for every later page, then reads it from [page] under [settings]: joined to
     * [joinedTo], the last page, when given (#579), else as a page of its own. With [editHint], the page ends on the hint
     * that the box can be adjusted (#608).
     */
    private suspend fun keepAndRead(job: Job, page: CapturedPage, box: RectF, settings: PageSettings, autoModeOn: Boolean, joinedTo: PageRecord?, editHint: Boolean) {
        withContext(Dispatchers.Main) {
            keepBox(box, page.bitmap)
            floatingButton?.setState(FloatingButtonView.State.TRANSLATING)
        }
        // Auto mode must neither go on to translate the whole screen nor take a changed box for a new page.
        autoMode.started(watchedFingerprint(page, box))
        // A box read alone must not leave the page before it to be reported.
        lastPage = joinedTo
        val recallBegunAt = pageRecall.timesTurnedOff
        translateCaptured(job, page, settings, autoModeOn, byAutoMode = false, recallBegunAt, region = box, joinedTo = joinedTo, boxEditHint = boxEditHint(resources, touchExploration()).takeIf { editHint })
    }

    /**
     * Leaves [line], which ends on the box-edit hint, on the status line for [HINT_NOTICE_MS] without holding the page's
     * job open: the double-tap the hint names works only once the page has ended (#608). On the main thread.
     */
    private fun showHint(line: String) {
        statusOverlay.showOrUpdate(line)
        hintJob = mainScope.launch {
            delay(HINT_NOTICE_MS)
            statusOverlay.remove()
        }
    }

    /** Takes a hint still showing off the status line, which the page about to start needs. On the main thread. */
    private fun dismissHint() {
        if (hintJob?.isActive == true) statusOverlay.remove()
        hintJob?.cancel()
    }

    private fun touchExploration(): Boolean = getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true

    /** Removes the drawn page, even one set aside, so the next page drawn shows. On the main thread. */
    private fun dropDrawnPage() {
        translationRenderOverlay.remove()
        pageAside.hidden = false
    }

    /** Runs [block] as the translation job; once it ends, the panel offers again what waits for no page translating. On the main thread. */
    private fun launchTranslation(block: suspend (Job) -> Unit) {
        dismissHint()
        // A page set aside must not come back over the capture, nor keep the next page drawn off the screen.
        if (pageAside.hidden) dropDrawnPage()
        translationJob = scope.launch { block(coroutineContext.job) }.apply {
            invokeOnCompletion { mainScope.launch { readingPanel?.refreshAvailability() } }
        }
    }

    /**
     * Checks the reading kit and screen sharing, then captures the screen: the newest frame for a page started
     * [byAutoMode], else a frame drawn after this call. Ends [job]'s page with the reason and returns null when any step fails.
     */
    private suspend fun captureToTranslate(job: Job, autoModeOn: Boolean, byAutoMode: Boolean): CapturedPage? {
        val statuses = modelManager.getAllModels().first().associate { it.id to it.status }
        val activeOcrSpec = modelManager.ocrSpecFor(sourceLanguageStore.load())
        val failure = when {
            !slotSelection.ready(statuses) || !readingModelFiles.all { it.exists() } || activeOcrSpec == null ->
                getString(R.string.service_reading_kit_missing)
            // Nothing is shown before the capture is in: a capsule on screen would cover part of the page it reads.
            !screenCaptureManager.isProjectionActive -> getString(R.string.service_screen_sharing_stopped)
            else -> null
        }
        val page = if (failure == null) capturePage(fresh = !byAutoMode) else null
        if (page == null) failTranslation(job, stoppedPage(resources, failure ?: getString(R.string.service_capture_failed), autoModeOn, byAutoMode))
        return page
    }

    /**
     * Shows the box layer over the screen [frame] was captured from and waits for the reader's drag, as a box in [frame]'s
     * pixels, or null for a box under 32 dp a side, a tap or a cancel.
     */
    private suspend fun drawnBox(frame: Bitmap): RectF? = boxFromLayer { finish ->
        regionBoxLayer.show(onDrawn = { start, end -> finish(inFrame(start, end, frame)) }, onCancelled = { finish(null) })
    }

    /**
     * Shows the box layer with [kept], a box in [frame]'s pixels, over the screen [frame] was captured from, and waits for
     * the reader to finish the edit: the box where they left it, in [frame]'s pixels, [kept] itself when they changed
     * nothing, or null when the system cancelled it.
     */
    private suspend fun editedBox(frame: Bitmap, kept: RectF): RectF? = boxFromLayer { finish ->
        val shown = onScreen(kept, frame).let { RectF(it.left, it.top, it.right, it.bottom) }
        regionBoxLayer.edit(
            shown,
            onEdited = { box ->
                // Mapped back to the frame, an untouched box could come out a pixel off and read as changed.
                finish(if (box == shown) kept else inFrame(PointF(box.left, box.top), PointF(box.right, box.bottom), frame) ?: kept)
            },
            onCancelled = { finish(null) }
        )
    }

    /**
     * Shows the box layer by [show] and waits for the box it hands to its finish call. The layer goes then; a cancelled
     * wait, such as a turn of the screen, removes it too. Only the layer runs on the main thread: [onDestroy] blocks it
     * while the job ends, so a wait held there could not end until that wait timed out.
     */
    private suspend fun boxFromLayer(show: (finish: (RectF?) -> Unit) -> Unit): RectF? = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { mainScope.launch { regionBoxLayer.remove() } }
        mainScope.launch {
            // A wait cancelled before the layer shows wants no layer, not one that flashes until its queued removal.
            if (!continuation.isActive) return@launch
            show { box ->
                regionBoxLayer.remove()
                if (continuation.isActive) continuation.resume(box)
            }
        }
    }

    /** The box dragged from [start] to [end], in screen pixels, in [frame]'s pixels, or null when it is too small to read. */
    private fun inFrame(start: PointF, end: PointF, frame: Bitmap): RectF? {
        val scale = captureToScreen(frame)
        return RegionBox.inCapture(start, end, scale.scaleX, scale.scaleY, frame.width, frame.height, resources.displayMetrics.density)
    }

    /** Where [box], in [frame]'s pixels, lands on the display. */
    private fun onScreen(box: RectF, frame: Bitmap): OverlayBounds =
        OverlayCoordinateMapper.map(floatArrayOf(box.left, box.top, box.right, box.bottom), captureToScreen(frame))

    /** How a pixel of [frame] lands on the display, which shows the capture stretched over all of it. */
    private fun captureToScreen(frame: Bitmap): OverlayCoordinateMapper.MapParams {
        val display = displayProbe.size
        return OverlayCoordinateMapper.params(frame.width, frame.height, display?.width ?: frame.width, display?.height ?: frame.height, 0, 0)
    }

    /** Keeps [box], drawn over [frame], for every later page, and marks it on screen (#582). On the main thread. */
    private fun keepBox(box: RectF, frame: Bitmap) {
        keptBox = box
        keptBoxMarker.show(onScreen(box, frame))
    }

    /** Lets the kept box go, if there is one, so later pages read the whole screen again. On the main thread. */
    private fun letGoOfKeptBox() {
        keptBox = null
        keptBoxMarker.remove()
        // An accessibility service must ask the button again for its actions, which no longer adjust a box (#608).
        floatingButton?.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
    }

    /**
     * The fingerprint auto mode tells [page] by, as [fingerprintNewestFrame] takes it: only the [kept] box's pixels while
     * a box is kept (#582), else the whole screen's.
     */
    private fun watchedFingerprint(page: CapturedPage, kept: RectF?): PageFingerprint =
        kept?.let { PageFingerprint.of(page.bitmap, page.ignored, it.toBounds()) } ?: page.fingerprint

    private fun RectF.toBounds() = OverlayBounds(left, top, right, bottom)

    /**
     * Runs the pipeline on [page], the whole screen or, with [region], only that box of it, streaming OCR previews and
     * bubbles to the main thread while [job] is active. A region joining [joinedTo], the last page, reads only what that
     * page left untranslated and is added to it (#579). Keeps the result as the last page, saves what this run translated to Recent
     * and the page to page recall, as of [recallBegunAt], then ends the page on screen, a joined page drawn whole. A page
     * that began as a region never reaches page recall: its fingerprint is the whole screen's, so a later tap would recall
     * only its boxes (#575).
     */
    private suspend fun translateCaptured(
        job: Job,
        page: CapturedPage,
        settings: PageSettings,
        autoModeOn: Boolean,
        byAutoMode: Boolean,
        recallBegunAt: Int,
        region: RectF? = null,
        joinedTo: PageRecord? = null,
        boxEditHint: String? = null
    ) {
        val bitmap = page.bitmap
        val callback = object : TranslationPipeline.PipelineCallback {
            /** Logs pipeline progress and shows the stage beside the floating button while the translation job is active. */
            override fun onStageProgress(stage: TranslationPipeline.Stage, progress: Float) {
                Log.i(TAG, "Pipeline progress stage=$stage progress=$progress")
                val message = stageMessage(
                    resources,
                    stage,
                    onServer = settings.translator == Translator.NETWORK_ID,
                    sourceLanguage = settings.sourceLanguage
                )
                mainScope.launch {
                    if (job.isActive) floatingButtonOverlay.showProgress(message, stageStep(stage))
                }
            }

            /** Logs a pipeline error and, while the translation job is active, swaps the progress capsule for its message. */
            override fun onError(stage: TranslationPipeline.Stage, message: String) {
                Log.e(TAG, "Pipeline error stage=$stage message=$message")
                showFailure(job, stoppedPage(resources, message, autoModeOn, byAutoMode))
            }

            /** Logs the completed page’s bubble count and timing. */
            override fun onComplete(result: PipelineResult) {
                Log.i(TAG, "Pipeline complete bubbles=${result.typesetBubbles.size} timeMs=${result.totalTimeMs}")
            }
        }

        val ocrStates = mutableListOf<OverlayBubbleState>()

        val onOcrComplete: (Int, String, RectF) -> Unit = { bubbleId, ocrText, bounds ->
            val state = OverlayBubbleState(
                bubbleId = bubbleId,
                bounds = OverlayBounds(bounds.left, bounds.top, bounds.right, bounds.bottom),
                ocrText = ocrText
            )
            ocrStates.add(state)
            mainScope.launch {
                // A cancel already cleared the screen; a late OCR hit must not redraw it.
                if (job.isActive) translationRenderOverlay.showOcrBubbles(ocrStates, bitmap.width, bitmap.height)
            }
        }
        val onBubble: (TypesetBubble) -> Unit = { bubble ->
            mainScope.launch {
                if (job.isActive) translationRenderOverlay.showTypesetBubble(bubble)
            }
        }
        val ignored = page.ignored.map { RectF(it.left, it.top, it.right, it.bottom) }
        val ocrSpec = modelManager.ocrSpecFor(settings.sourceLanguage)
        if (ocrSpec == null || !translationPipeline.ensureOcr(ocrSpec)) {
            failTranslation(job, stoppedPage(resources, getString(R.string.service_reading_kit_load_failed), autoModeOn, byAutoMode))
            return
        }

        val record = if (region == null) {
            translationPipeline.processPage(
                bitmap,
                callback = callback,
                onOcrComplete = onOcrComplete,
                onBubble = onBubble,
                ignoredRegions = ignored,
                targetLanguage = settings.targetLanguage,
                glossary = settings.glossary,
                sourceLanguage = settings.sourceLanguage,
                readingDirection = settings.readingDirection
            )?.let { PageRecord(bitmap, page.fingerprint, it, settings, recalled = false) }
        } else {
            translationPipeline.processRegion(
                bitmap,
                region,
                callback = callback,
                onOcrComplete = onOcrComplete,
                onBubble = onBubble,
                ignoredRegions = ignored,
                targetLanguage = settings.targetLanguage,
                glossary = settings.glossary,
                drawnGlyphBoxes = joinedTo?.page?.drawnGlyphBoxes().orEmpty(),
                drawnBubbles = joinedTo?.page?.typesetBubbles.orEmpty(),
                firstId = joinedTo?.page?.nextBubbleId() ?: 1,
                sourceLanguage = settings.sourceLanguage,
                readingDirection = settings.readingDirection
            )?.let { read ->
                val box = PageBox(floatArrayOf(region.left, region.top, region.right, region.bottom), read.found, read.page)
                joinedTo?.joined(box) ?: PageRecord(bitmap, page.fingerprint, read.page, settings, recalled = false, boxes = listOf(box))
            }
        }
        if (record != null) lastPage = record
        // A joined page's run is the box just added to it; any other page's run is the page.
        val result = if (joinedTo != null) record?.boxes?.last()?.result else record?.page
        val end = pageEnd(resources, result, translationSelection.translator(settings.translator), autoModeOn, region = region != null, byAutoMode = byAutoMode, boxEditHint = boxEditHint)
        if (end.switchesAutoModeOff) autoModeStore.save(false)
        val shown = end.shown
        if (record != null && shown != null && shown.translationResult.translations.isNotEmpty()) {
            savePage(shown)
            // A setting changed mid-page leaves a result made under neither snapshot.
            if (pageSettings() == settings && beganOnWholeScreen(record.page, record.boxes)) {
                pageRecall.remember(record.fingerprint, settings, record.page, recallBegunAt)
            }
        }
        // Only the phone's own failure says something about its model files; another translator's leaves nothing to recheck.
        if (end.failure != null && settings.translator == Translator.ON_DEVICE_ID) {
            // The row that said READY has no file behind it: put the picker right now, rather
            // than leaving it to the next Home or Settings visit (#308).
            modelManager.refreshModelList()
        }
        val noticeMs = if (end.failure != null) FAILURE_NOTICE_MS else NOTICE_MS
        // pageEnd puts the hint on every line it gives a page with no failure.
        val hinted = end.statusLine?.takeIf { boxEditHint != null && end.failure == null }
        // Drawn whole even when the box added nothing, so the reader is back where they were (#579).
        val drawn = if (joinedTo != null) record?.page else shown
        withContext(Dispatchers.Main) {
            floatingButtonOverlay.hideProgress()
            if (drawn != null && hinted != null) {
                showFinishedPage(drawn, notice = null)
                showHint(hinted)
            } else if (drawn != null) {
                showFinishedPage(drawn, end.statusLine, noticeMs, tapAction(end.action))
            } else {
                // The OCR pass may already have drawn its bubbles, and that overlay is
                // untouchable — without this the reader is left with pinned Japanese (#308).
                translationRenderOverlay.remove()
                end.statusLine?.let { statusOverlay.showOrUpdate(it, tapAction(end.action)) }
                delay(noticeMs)
                statusOverlay.remove()
            }
            floatingButton?.setState(FloatingButtonView.State.IDLE)
        }
    }

    /**
     * Captures the screen, a frame drawn after this call when [fresh], and fingerprints it off the main thread. The
     * fingerprint also leaves out a kept box's frame and "×", which the frame the box was drawn on lacks (#582); they
     * stay out of the ignored regions, which drop the bubbles centred in them.
     */
    private suspend fun capturePage(fresh: Boolean): CapturedPage? {
        Log.i(TAG, "Capture begin fresh=$fresh projectionActive=${screenCaptureManager.isProjectionActive}")
        val bitmap = captureBitmap(fresh)
        Log.i(TAG, "Capture result isNull=${bitmap == null}")
        if (bitmap == null) return null
        val (ignored, marker) = withContext(Dispatchers.Main) { ignoredRegions(bitmap.width) to keptBoxMarker.drawnBounds() }
        return withContext(Dispatchers.Default) {
            val fingerprintStart = System.currentTimeMillis()
            CapturedPage(bitmap, ignored, PageFingerprint.of(bitmap, ignored + marker)).also {
                Log.i(TAG, "Fingerprint ms=${System.currentTimeMillis() - fingerprintStart}")
            }
        }
    }

    private suspend fun captureBitmap(fresh: Boolean) = suspendCancellableCoroutine { continuation ->
        screenCaptureManager.captureScreen(fresh) { bitmap ->
            if (continuation.isActive) {
                continuation.resume(bitmap)
            }
        }
    }

    /** Draws a finished page on the main thread, then shows [notice] above it for [noticeMs], running [onTap] when it is tapped. */
    private suspend fun showFinishedPage(page: PipelineResult, notice: String?, noticeMs: Long = NOTICE_MS, onTap: (() -> Unit)? = null) {
        if (page.typesetBubbles.isEmpty()) {
            translationRenderOverlay.remove()
        } else {
            translationRenderOverlay.show(
                page.typesetBubbles,
                page.pageWidth,
                page.pageHeight,
                page.translationResult.targetLanguage,
                page.translationResult.sourceLanguage
            )
            // The page's window takes touches and was added above the button, which must still get its gestures (#609).
            // A kept box's "×" stays below it, so a tap on a bubble or a card is the page's wherever it lands (#627).
            floatingButtonOverlay.bringToFront()
        }
        statusOverlay.remove()
        // Not a toast: Android drops toasts from a background app without notification permission.
        // Re-adding the status line after the page keeps it above the drawn bubbles.
        notice?.let {
            statusOverlay.showOrUpdate(it, onTap)
            delay(noticeMs)
            statusOverlay.remove()
        }
    }

    /**
     * The status bar while it is shown, the status line under it and the floating button: they differ
     * between two captures of one page, and no bubble there is the reader's. Read on the main thread once the capture is in.
     */
    private fun ignoredRegions(pageWidth: Int): List<OverlayBounds> = listOfNotNull(
        OverlayBounds(0f, 0f, pageWidth.toFloat(), statusBarHeight().toFloat()),
        statusOverlay.boundsOnScreen(),
        floatingButton?.boundsOnScreen()
    )

    /**
     * Returns the height in pixels of the status bar while it is shown, and zero while the reader hides
     * it, since the reader then puts manga in its strip (#377). Before R nothing public tells an overlay
     * whether the bar is shown, so the legacy dimension always applies, or zero if it is unavailable.
     */
    @SuppressLint("DiscouragedApi", "InternalInsetResource")
    private fun statusBarHeight(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        windowManager.currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.statusBars()).top
    } else {
        resources.getIdentifier("status_bar_height", "dimen", "android").let { id ->
            if (id == 0) 0 else resources.getDimensionPixelSize(id)
        }
    }

    /**
     * Snapshots the translator, the model choices, generation and runtime limits, rendering settings, source and target
     * languages, and name glossary used as the recall key. The server's model is in it, its address is not (ADR-0023).
     */
    private fun pageSettings(): PageSettings {
        val sourceLanguage = sourceLanguageStore.load()
        return overlayPageSettings(
            pageTranslator = translatorChoice.forPage(),
            translationModel = slotSelection.selectedId(ModelType.LLM),
            detectionModel = slotSelection.selectedId(ModelType.DETECTION),
            generation = translationSelection.generationProfile().params,
            runtime = ResourceLimitsStore(sharedPreferences).runtime(),
            detectionThreshold = translationPipeline.confidenceThreshold,
            fontScale = translationPipeline.fontSizeScale,
            sourceLanguage = sourceLanguage,
            readingDirection = readingDirectionStore.load().resolve(sourceLanguage),
            targetLanguage = TargetLanguageStore(sharedPreferences).load(),
            glossary = NameGlossaryStore(sharedPreferences).entriesInUse()
        )
    }

    private suspend fun savePage(result: PipelineResult) {
        val translatedText = result.translationResult.translations.joinToString("\n") { translation ->
            "[${translation.bubbleId}] ${translation.originalText} → ${translation.translatedText}"
        }
        if (translatedText.isBlank()) return
        sessionManager.savePage(
            sourceApp = "manual",
            sourceImagePath = "",
            translatedText = translatedText,
            sourceLanguage = result.translationResult.sourceLanguage.code,
            targetLanguage = result.translationResult.targetLanguage.code,
            bubbleCount = result.translationResult.translations.size,
            translationTimeMs = result.totalTimeMs
        )
    }

    private suspend fun failTranslation(job: Job, stopped: StoppedPage) {
        Log.e(TAG, stopped.statusLine.orEmpty())
        showFailure(job, stopped)
        withContext(Dispatchers.Main) {
            delay(1500)
            statusOverlay.remove()
            floatingButton?.setState(FloatingButtonView.State.IDLE)
        }
    }

    private fun persistButtonPosition(x: Int, y: Int) {
        buttonPositionX = x
        buttonPositionY = y
        sharedPreferences.edit()
            .putInt(Constants.PREF_BUTTON_POSITION_X, x)
            .putInt(Constants.PREF_BUTTON_POSITION_Y, y)
            .apply()
    }

    /** Ends the progress capsule and shows how the [stopped] page ends, unless the reader already cancelled [job]. */
    private fun showFailure(job: Job, stopped: StoppedPage) {
        mainScope.launch {
            if (job.isActive) {
                floatingButtonOverlay.hideProgress()
                if (stopped.switchesAutoModeOff) autoModeStore.save(false)
                stopped.statusLine?.let(statusOverlay::showOrUpdate)
            }
        }
    }

    private fun notifyStartFailed(reason: String) {
        Log.e(TAG, reason)
        sendBroadcast(
            Intent(ACTION_SERVICE_START_FAILED)
                .setPackage(packageName)
                .putExtra(EXTRA_FAILURE_REASON, reason)
        )
    }

}

/** Builds the intent [OverlayService] uses to bring [MainActivity] to the front for a language offer or route (#338, #679). */
internal fun openAppIntent(
    context: Context,
    language: TargetLanguage? = null,
    sourceLanguage: SourceLanguage? = null,
    destination: AppDestination? = null
): Intent = Intent(context, MainActivity::class.java)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    .apply { language?.let { putExtra(MainActivity.EXTRA_TARGET_LANGUAGE, it.code) } }
    .apply { sourceLanguage?.let { putExtra(Constants.PREF_SOURCE_LANGUAGE, it.code) } }
    .apply { destination?.let { putExtra(MainActivity.EXTRA_ROUTE, it.route) } }

/** Applies a source-language choice from the reading panel: either deep-links an offer or saves, clears drawn bubbles, and updates the chip (#679, #687). */
internal suspend fun applySourceChoice(
    source: SourceLanguage,
    switchSource: suspend (SourceLanguage) -> LanguageSwitch,
    saveSource: (SourceLanguage) -> Unit,
    clearDrawnPage: () -> Unit,
    updateSwitch: () -> Unit,
    openOffer: (SourceLanguage) -> Unit,
    onSourceReady: (SourceLanguage) -> Unit = {}
) {
    if (switchSource(source) is LanguageSwitch.SourceOffer) {
        openOffer(source)
    } else {
        saveSource(source)
        clearDrawnPage()
        updateSwitch()
        onSourceReady(source)
    }
}

/** Download hint shown beside an on-demand OCR pack in the reading panel until its model is READY (#687). */
internal fun sourceOcrHint(resources: Resources, source: SourceLanguage, readyModelIds: Set<String>): String? {
    val ocrId = ModelManager.ocrModelIdFor(source)
    if (ocrId == ModelManager.SLOT_DEFAULTS.getValue(ModelType.OCR) || ocrId in readyModelIds) return null
    return resources.getString(R.string.service_ocr_download_hint, ModelManager.totalSizeBytes(ocrId).toFileSizeString())
}

/** Builds a [PageSettings] snapshot whose [PageSettings.ocrModel] matches [sourceLanguage]'s active OCR pack (#687). */
internal fun overlayPageSettings(
    pageTranslator: PageTranslator,
    translationModel: String?,
    detectionModel: String?,
    generation: GenerationParams,
    runtime: RuntimeLimits,
    detectionThreshold: Float,
    fontScale: Float,
    sourceLanguage: SourceLanguage,
    readingDirection: ReadingDirection,
    targetLanguage: TargetLanguage,
    glossary: List<GlossaryEntry>
): PageSettings = PageSettings(
    translator = pageTranslator.translator,
    serverModel = pageTranslator.serverModel,
    translationModel = translationModel,
    detectionModel = detectionModel,
    ocrModel = ModelManager.ocrModelIdFor(sourceLanguage),
    generation = generation,
    runtime = runtime,
    detectionThreshold = detectionThreshold,
    fontScale = fontScale,
    sourceLanguage = sourceLanguage,
    readingDirection = readingDirection,
    targetLanguage = targetLanguage,
    glossary = glossary
)
