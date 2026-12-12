package com.yomu.pipeline.ocr

import android.graphics.Bitmap
import com.yomu.ml.OnnxRuntime
import com.yomu.pipeline.OcrModelSpec

data class OcrResult(
    val text: String,
    /** The decoder's mean probability for the tokens it chose, the stop token included. */
    val confidence: Float,
    val boundingBox: FloatArray
) {
    /** A read this unsure is likely garbled, art or a text-free balloon, and is not worth translating (#366). */
    val unsure: Boolean get() = confidence < OcrEngine.MIN_CONFIDENCE
}

/**
 * Owns the active [OcrReader] for the pipeline and swaps backends cleanly when [load] is called with a new
 * [OcrModelSpec].
 */
class OcrEngine internal constructor(
    private val openReader: (OcrModelSpec) -> OcrReader?
) {

    constructor(onnxRuntime: OnnxRuntime) : this(openReader = { spec -> loadReader(onnxRuntime, spec) })

    companion object {
        // Hayai's mean confidence sits near 0.99 for right and wrong reads alike. On JMangaBench_Read at the 192 patch
        // cap, this gate drops 52 of 7,789 reads, 42 of them wrong; 0.90 drops 46 more wrong and 31 more right, and the
        // lowest token probability separates no better (#510). Art reads as "...", which readsAsJapanese drops.
        const val MIN_CONFIDENCE = 0.85f

        private fun loadReader(onnxRuntime: OnnxRuntime, spec: OcrModelSpec): OcrReader? = when (spec) {
            is OcrModelSpec.Hayai -> HayaiOcrReader(onnxRuntime).takeIf { it.load(spec) }
            is OcrModelSpec.PpOcrV6 -> CtcLineOcrReader(onnxRuntime).takeIf { it.load(spec) }
        }
    }

    private var activeReader: OcrReader? = null

    /** Releases any active reader, then loads the reader described by [spec]; true only when it is ready. */
    fun load(spec: OcrModelSpec): Boolean {
        release()
        val reader = openReader(spec) ?: return false
        if (!reader.isLoaded()) {
            reader.release()
            return false
        }
        activeReader = reader
        return true
    }

    /** Loads Hayai v2.7 from its four files; true only when all four loaded. */
    fun loadModel(prefillPath: String, decodePath: String, tokenizerPath: String, positionsPath: String): Boolean =
        load(OcrModelSpec.Hayai(prefillPath, decodePath, tokenizerPath, positionsPath))

    fun isModelLoaded(): Boolean = activeReader?.isLoaded() == true

    /** The text of [region], or null when no reader is loaded or inference fails. */
    fun extractText(region: Bitmap): OcrResult? = activeReader?.extractText(region)

    fun release() {
        activeReader?.release()
        activeReader = null
    }
}
