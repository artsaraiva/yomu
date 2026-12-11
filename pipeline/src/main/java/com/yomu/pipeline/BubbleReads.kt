package com.yomu.pipeline

import android.graphics.Bitmap
import android.util.Log
import com.yomu.core.SourceLanguage
import com.yomu.pipeline.bubble.Bubble
import com.yomu.pipeline.ocr.OcrEngine
import com.yomu.pipeline.ocr.OcrResult
import com.yomu.pipeline.translation.readsAs
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/**
 * What OCR made of a page's bubbles, by bubble id: [all] holds every read in the page's source script, [translatable]
 * those of them OCR is sure enough of to translate, and [dropped] the text of reads outside that script.
 */
internal class BubbleReads(val all: Map<Int, OcrResult>, val translatable: Map<Int, OcrResult>, val dropped: Map<Int, String>)

/**
 * Reads each of [bubbles] from its glyph box in [page], in order, keeping reads that match [sourceLanguage], calling
 * [onRead] for each read worth translating and [onProgress] with the share of bubbles read so far. Propagates
 * cancellation between bubbles.
 */
internal suspend fun OcrEngine.readBubbles(
    page: Bitmap,
    bubbles: List<Bubble>,
    sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE,
    onRead: (Bubble, OcrResult) -> Unit,
    onProgress: (Float) -> Unit
): BubbleReads {
    val all = linkedMapOf<Int, OcrResult>()
    val translatable = mutableMapOf<Int, OcrResult>()
    val dropped = mutableMapOf<Int, String>()
    for ((index, bubble) in bubbles.withIndex()) {
        val crop = CropBoundsCalculator.clamp(
            bitmapWidth = page.width,
            bitmapHeight = page.height,
            left = bubble.boundingBox.left.toInt(),
            top = bubble.boundingBox.top.toInt(),
            width = bubble.boundingBox.width().toInt(),
            height = bubble.boundingBox.height().toInt()
        )
        val result = extractText(Bitmap.createBitmap(page, crop.x, crop.y, crop.width, crop.height))
        coroutineContext.ensureActive()
        if (result != null && result.text.readsAs(sourceLanguage)) {
            all[bubble.id] = result
            // A garbled read comes back as confident wrong English, so its bubble keeps its art (#366).
            if (result.unsure) {
                Log.i(TAG, "Skipping unsure read bubble=${bubble.id} confidence=${result.confidence}")
            } else {
                translatable[bubble.id] = result
                onRead(bubble, result)
            }
        } else if (result != null && result.text.isNotBlank()) {
            dropped[bubble.id] = result.text
        }
        onProgress((index + 1).toFloat() / bubbles.size)
    }
    return BubbleReads(all, translatable, dropped)
}

// The pipeline's own tag, as before these reads left TranslationPipeline, so log filters on it still catch them.
private const val TAG = "TranslationPipeline"
