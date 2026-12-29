package com.yomu.pipeline

import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Log
import com.yomu.core.GlossaryEntry
import com.yomu.core.ReadingDirection
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.bubble.Bubble
import com.yomu.pipeline.bubble.BubbleDetector
import com.yomu.pipeline.bubble.RegionFound
import com.yomu.pipeline.bubble.bubbleRenderAreas
import com.yomu.pipeline.bubble.centeredOutside
import com.yomu.pipeline.bubble.cropToRegion
import com.yomu.pipeline.bubble.regionBubbles
import com.yomu.pipeline.context.ContextAssembler
import com.yomu.pipeline.ocr.OcrEngine
import com.yomu.pipeline.translation.TranslationEngine
import com.yomu.pipeline.typesetting.PageFontSizes
import com.yomu.pipeline.typesetting.TypesetBubble
import com.yomu.pipeline.typesetting.Typesetter
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class TranslationPipeline(
    private val bubbleDetector: BubbleDetector,
    private val ocrEngine: OcrEngine,
    private val contextAssembler: ContextAssembler,
    private val translationEngine: TranslationEngine,
    private val typesetter: Typesetter
) {

    companion object {
        private const val TAG = "TranslationPipeline"
    }

    enum class Stage { BUBBLE_DETECTION, OCR, CONTEXT_ASSEMBLY, TRANSLATION, DONE, ERROR }

    interface PipelineCallback {
        fun onStageProgress(stage: Stage, progress: Float)
        fun onError(stage: Stage, message: String)
        fun onComplete(result: PipelineResult)
    }

    private var currentStage = Stage.ERROR
    private var loadedOcrSpec: OcrModelSpec? = null
    var modelPaths: ModelPaths? = null
    var fontSizeScale: Float = 1.0f
    /** Read at the start of every page, so a Settings change applies on the next capture (#227). */
    @Volatile var confidenceThreshold: Float = BubbleDetector.DEFAULT_CONFIDENCE_THRESHOLD
    /** Capture-to-typeset time of the most recent finished page, for the in-app resource readout (#422); null before any. */
    @Volatile var lastPageTotalMs: Long? = null
        private set

    fun getCurrentStage(): Stage = currentStage

    fun isModelLoaded(): Boolean = bubbleDetector.isModelLoaded() && ocrEngine.isModelLoaded()

    suspend fun loadModels(paths: ModelPaths): Boolean = withContext(Dispatchers.IO) {
        val bubbleLoaded = bubbleDetector.isModelLoaded() || bubbleDetector.loadModel(paths.bubbleDetectionPath)
        val ocrLoaded = loadOcr(paths.ocr)
        bubbleLoaded && ocrLoaded
    }

    /** Held by a page run, so a model is never unloaded while a native session is still using it. */
    private val inference = Mutex()

    /** Swaps OCR to [spec] under [inference] when needed, skipping reload when [spec] is already active (#687). */
    suspend fun ensureOcr(spec: OcrModelSpec): Boolean = inference.withLock {
        modelPaths = modelPaths?.copy(ocr = spec)
        withContext(Dispatchers.IO) { loadOcr(spec) }
    }

    private fun loadOcr(spec: OcrModelSpec): Boolean {
        if (loadedOcrSpec == spec && ocrEngine.isModelLoaded()) return true
        return ocrEngine.load(spec).also { loaded -> loadedOcrSpec = spec.takeIf { loaded } }
    }

    /**
     * Serializes page processing with model unloading and emits OCR previews followed by typeset bubbles.
     * A bubble centered in one of [ignoredRegions], such as the status bar, is never read.
     * The page is translated into [targetLanguage], with [glossary] applied to its source text.
     * Callbacks run in the processing coroutine; UI callers must dispatch to the main thread.
     * Returns null on processing failure and propagates cancellation.
     */
    suspend fun processPage(
        bitmap: Bitmap,
        callback: PipelineCallback? = null,
        onOcrComplete: ((bubbleId: Int, ocrText: String, bounds: RectF) -> Unit)? = null,
        onBubble: ((TypesetBubble) -> Unit)? = null,
        ignoredRegions: List<RectF> = emptyList(),
        targetLanguage: TargetLanguage,
        glossary: List<GlossaryEntry> = emptyList(),
        sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE,
        readingDirection: ReadingDirection = sourceLanguage.defaultReadingDirection
    ): PipelineResult? = inference.withLock {
        runPage(bitmap, callback, onOcrComplete, onBubble, targetLanguage, sourceLanguage, readingDirection, glossary, occupiedBoxes = emptyList()) { page ->
            bubbleDetector.detect(page, confidenceThreshold).centeredOutside(ignoredRegions)
        }
    }

    /**
     * Reads only [region] of [bitmap], a box in its pixels, as a page of its own, otherwise as [processPage] does. The
     * detector looks at the crop, the box is read as one bubble when no bubble is left in it, and every later stage runs
     * on the whole [bitmap], so a box drawn through a balloon still fills the balloon. A region joining a page passes the
     * original [drawnGlyphBoxes] to skip duplicate reads and [drawnBubbles] to reserve their full paint, including any
     * growth. Its bubbles are numbered from [firstId], one past the page's highest, so ids stay unique.
     */
    suspend fun processRegion(
        bitmap: Bitmap,
        region: RectF,
        callback: PipelineCallback? = null,
        onOcrComplete: ((bubbleId: Int, ocrText: String, bounds: RectF) -> Unit)? = null,
        onBubble: ((TypesetBubble) -> Unit)? = null,
        ignoredRegions: List<RectF> = emptyList(),
        targetLanguage: TargetLanguage,
        glossary: List<GlossaryEntry> = emptyList(),
        drawnGlyphBoxes: List<RectF> = emptyList(),
        firstId: Int = 1,
        sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE,
        readingDirection: ReadingDirection = sourceLanguage.defaultReadingDirection,
        drawnBubbles: List<TypesetBubble> = emptyList()
    ): RegionResult? = inference.withLock {
        var found = RegionFound.DETECTED
        // A shaped bubble also paints its cover box, already included in the original glyphs.
        val occupied = drawnGlyphBoxes + drawnBubbles.map { it.boundingBox.let { box -> RectF(box[0], box[1], box[2], box[3]) } }
        runPage(bitmap, callback, onOcrComplete, onBubble, targetLanguage, sourceLanguage, readingDirection, glossary, occupied) { page ->
            val (crop, box) = cropToRegion(page, region)
            val detected = bubbleDetector.detect(crop, confidenceThreshold)
            regionBubbles(box, detected, ignoredRegions + drawnGlyphBoxes, firstId).also { found = it.found }.bubbles
        }?.let { RegionResult(it, found) }
    }

    /** Releases the detector after any active page finishes using its native session. */
    suspend fun unloadDetection() = inference.withLock { bubbleDetector.release() }
    suspend fun unloadOcr() = inference.withLock { loadedOcrSpec = null; ocrEngine.release() }
    suspend fun unloadTranslation() = inference.withLock { translationEngine.close() }

    /**
     * Finds a page's bubbles with [findBubbles], then reads and translates them through [translateBubbles], with their fill
     * clear of [occupiedBoxes]. Returns null after reporting a failure through [callback]; propagates cancellation.
     */
    private suspend fun runPage(
        bitmap: Bitmap,
        callback: PipelineCallback?,
        onOcrComplete: ((bubbleId: Int, ocrText: String, bounds: RectF) -> Unit)?,
        onBubble: ((TypesetBubble) -> Unit)?,
        targetLanguage: TargetLanguage,
        sourceLanguage: SourceLanguage,
        readingDirection: ReadingDirection,
        glossary: List<GlossaryEntry>,
        occupiedBoxes: List<RectF>,
        findBubbles: (Bitmap) -> List<Bubble>
    ): PipelineResult? {
        val clock = StageClock()
        try {
            if (!isModelLoaded()) {
                val paths = modelPaths
                if (paths == null) {
                    callback?.onError(Stage.BUBBLE_DETECTION, "Part of the reading kit is missing. Open Yomu to finish setup.")
                    currentStage = Stage.ERROR
                    return null
                }
                currentStage = Stage.BUBBLE_DETECTION
                callback?.onStageProgress(Stage.BUBBLE_DETECTION, 0.0f)
                Log.i(TAG, "loadModels start")
                loadModels(paths)
                Log.i(TAG, "loadModels complete modelsLoaded=${isModelLoaded()}")
            }

            if (!isModelLoaded()) {
                callback?.onError(Stage.BUBBLE_DETECTION, "Couldn't load the reading kit. Try again.")
                currentStage = Stage.ERROR
                return null
            }

            currentStage = Stage.BUBBLE_DETECTION
            callback?.onStageProgress(Stage.BUBBLE_DETECTION, 0.0f)
            clock.restart()
            val bubbles = findBubbles(bitmap)
            coroutineContext.ensureActive()
            clock.end(Stage.BUBBLE_DETECTION)
            callback?.onStageProgress(Stage.BUBBLE_DETECTION, 0.2f)

            if (bubbles.isEmpty()) {
                callback?.onError(Stage.BUBBLE_DETECTION, NO_BUBBLES_FOUND)
                currentStage = Stage.ERROR
                return null
            }
            return translateBubbles(bitmap, bubbles, clock, callback, onOcrComplete, onBubble, targetLanguage, sourceLanguage, readingDirection, glossary, occupiedBoxes)
        } catch (e: CancellationException) {
            // A reader cancel (#76), not a failure: no error callback, no "Translation failed".
            throw e
        } catch (e: Exception) {
            callback?.onError(currentStage, e.message ?: "Unknown error")
            currentStage = Stage.ERROR
            return null
        }
    }

    /**
     * Reads [bubbles] from [bitmap], prepares render bounds clear of [occupiedBoxes], then typesets each answered bubble
     * as it arrives. Records first-bubble latency and returns final bubbles in detection order.
     */
    private suspend fun translateBubbles(
        bitmap: Bitmap,
        bubbles: List<Bubble>,
        clock: StageClock,
        callback: PipelineCallback?,
        onOcrComplete: ((bubbleId: Int, ocrText: String, bounds: RectF) -> Unit)?,
        onBubble: ((TypesetBubble) -> Unit)?,
        targetLanguage: TargetLanguage,
        sourceLanguage: SourceLanguage,
        readingDirection: ReadingDirection,
        glossary: List<GlossaryEntry>,
        occupiedBoxes: List<RectF>
    ): PipelineResult {
        currentStage = Stage.OCR
        callback?.onStageProgress(Stage.OCR, 0.2f)
        val reads = ocrEngine.readBubbles(
            bitmap, bubbles, sourceLanguage = sourceLanguage,
            onRead = { bubble, read -> onOcrComplete?.invoke(bubble.id, read.text, bubble.boundingBox) },
            onProgress = { share -> callback?.onStageProgress(Stage.OCR, 0.2f + share * 0.3f) }
        )
        clock.end(Stage.OCR)

        currentStage = Stage.CONTEXT_ASSEMBLY
        callback?.onStageProgress(Stage.CONTEXT_ASSEMBLY, 0.5f)
        val pageContext = contextAssembler.assemble(bubbles, reads.translatable, bitmap, readingDirection)
        // Typeset into the bubble interior; boundingBox stays the detector's glyph box, which
        // OCR crops and panel grouping are tuned to. Computed before translation so each bubble
        // is typeset the moment it arrives.
        val detectedBounds = bubbles.associate { bubble ->
            bubble.id to with(bubble.boundingBox) { floatArrayOf(left, top, right, bottom) }
        }
        val areasStart = System.nanoTime()
        val balloonBounds = bubbles.mapNotNull { bubble ->
            bubble.balloonBox?.let { bubble.id to floatArrayOf(it.left, it.top, it.right, it.bottom) }
        }.toMap()
        val drawn = occupiedBoxes.map { floatArrayOf(it.left, it.top, it.right, it.bottom) }
        val renderAreas = bubbleRenderAreas(bitmap, detectedBounds, balloonBounds, drawn, typesetter.pixelsPerSp)
        var typesetNanos = System.nanoTime() - areasStart
        typesetter.fontSizeScale = fontSizeScale
        clock.end(Stage.CONTEXT_ASSEMBLY)
        callback?.onStageProgress(Stage.CONTEXT_ASSEMBLY, 0.6f)

        currentStage = Stage.TRANSLATION
        callback?.onStageProgress(Stage.TRANSLATION, 0.6f)
        // Only answered bubbles arrive, so an unanswered one gets no box and the reader sees the art under it (#330).
        val arrived = mutableMapOf<Int, TypesetBubble>()
        val pageSizes = PageFontSizes()
        var firstBubbleAt: Long? = null
        val translationResult = translationEngine.translate(pageContext.blocks, targetLanguage, glossary, sourceLanguage) { translated ->
            val typesetStart = System.nanoTime()
            val typeset = typesetter.typeset(translated, renderAreas.getValue(translated.bubbleId), pageSizes)
            typesetNanos += System.nanoTime() - typesetStart
            if (firstBubbleAt == null) firstBubbleAt = System.currentTimeMillis()
            arrived[typeset.bubbleId] = typeset
            onBubble?.invoke(typeset)
        }
        coroutineContext.ensureActive()
        clock.end(Stage.TRANSLATION)
        // Detection order, as the preview stacks them, so overlapping boxes keep their stacking.
        val typesetBubbles = bubbles.mapNotNull { arrived[it.id] }
        callback?.onStageProgress(Stage.TRANSLATION, 1.0f)

        currentStage = Stage.DONE

        val result = PipelineResult(
            typesetBubbles, translationResult, bitmap.width, bitmap.height,
            totalTimeMs = System.currentTimeMillis() - clock.startTime,
            timeToFirstBubbleMs = firstBubbleAt?.let { it - clock.startTime },
            stageTimesMs = clock.stageTimesMs, bubbleBounds = detectedBounds,
            reads = reads.all, droppedReads = reads.dropped, typesetMs = typesetNanos / 1_000_000
        )
        lastPageTotalMs = result.totalTimeMs
        callback?.onComplete(result)
        return result
    }

    fun release() = translationEngine.endSession()

    fun close() {
        loadedOcrSpec = null
        bubbleDetector.release()
        ocrEngine.release()
        translationEngine.close()
    }
}
