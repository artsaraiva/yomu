package com.yomu.pipeline.ocr

import android.graphics.Bitmap

/**
 * Reads text from one cropped bubble image. Each OCR backend (Hayai v2.7, PP-OCRv6) sits behind this interface so
 * [OcrEngine] and the pipeline stay independent of how a model loads and decodes.
 */
interface OcrReader {

    /** The text of [region], or null when this reader is not loaded or inference fails. */
    fun extractText(region: Bitmap): OcrResult?

    /** True when every graph and table required by this reader is loaded. */
    fun isLoaded(): Boolean

    /** Releases native sessions and in-memory tables held by this reader. */
    fun release()
}
