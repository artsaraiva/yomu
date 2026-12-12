package com.yomu.pipeline.ocr

import android.graphics.Bitmap
import com.yomu.ml.OnnxRuntime
import com.yomu.pipeline.OcrModelSpec
import java.io.File
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Reads one Chinese bubble crop with PP-OCRv6 (ADR-0027): [DbLineDetector] splits the crop into ordered lines or
 * vertical columns, tall columns rotate 90° CCW to horizontal, and `PP-OCRv6_small_rec` decodes each line with
 * greedy CTC before joining non-empty lines with no separator.
 */
class CtcLineOcrReader(private val onnxRuntime: OnnxRuntime) : OcrReader {

    private val lineDetector = DbLineDetector(onnxRuntime)
    private var recPath: String? = null
    private var vocab: List<String>? = null

    /**
     * Loads `det.onnx`, `rec.onnx`, and the UTF-8 character dictionary from [spec]; true only when all three loaded.
     * Any partially loaded model is released on failure.
     */
    fun load(spec: OcrModelSpec.PpOcrV6): Boolean {
        release()
        val detLoaded = lineDetector.load(spec.detPath)
        val recLoaded = detLoaded && onnxRuntime.loadModel(spec.recPath)
        val loadedVocab = if (recLoaded) loadCtcVocab(spec.dictPath) else null
        if (!recLoaded || loadedVocab == null) {
            if (detLoaded) lineDetector.release()
            if (recLoaded) onnxRuntime.releaseModel(spec.recPath)
            return false
        }
        recPath = spec.recPath
        vocab = loadedVocab
        if (!isLoaded()) {
            release()
            return false
        }
        return true
    }

    override fun isLoaded(): Boolean =
        lineDetector.isLoaded() && recPath?.let(onnxRuntime::isModelLoaded) == true && vocab != null

    override fun extractText(region: Bitmap): OcrResult? {
        if (!isLoaded()) return null
        val path = recPath ?: return null
        val currentVocab = vocab ?: return null
        val width = region.width
        val height = region.height
        if (width <= 0 || height <= 0) return null

        val pixels = IntArray(width * height)
        region.getPixels(pixels, 0, width, 0, 0, width, height)
        val lines = lineDetector.detectLines(pixels, width, height)
        val parts = mutableListOf<String>()
        var confSum = 0.0

        for (line in lines) {
            val cropWidth = (line.right.coerceIn(0, width) - line.left.coerceIn(0, width))
            val cropHeight = (line.bottom.coerceIn(0, height) - line.top.coerceIn(0, height))
            if (cropWidth <= 0 || cropHeight <= 0) continue

            val cropped = cropPixels(pixels, width, line.left.coerceIn(0, width), line.top.coerceIn(0, height), cropWidth, cropHeight)
            val (oriented, dims) = if (line.vertical) {
                rotate90Ccw(cropped, cropWidth, cropHeight)
            } else {
                cropped to (cropWidth to cropHeight)
            }
            val (tensor, shape) = prepareCtcInput(oriented, dims.first, dims.second)
            val output = onnxRuntime.runFloatTensor(path, REC_INPUT_NAME, tensor, shape) ?: return null
            val (timeSteps, numClasses) = outputDimensions(output.shape) ?: return null
            val (lineText, lineConf) = decodeCtcGreedy(output.data, timeSteps, numClasses, currentVocab)
            if (lineText.isNotEmpty()) {
                parts += lineText
                confSum += lineConf.toDouble()
            }
        }

        val text = parts.joinToString("").trim()
        val confidence = if (parts.isNotEmpty()) (confSum / parts.size).toFloat() else 0f
        return OcrResult(
            text = text,
            confidence = confidence,
            boundingBox = floatArrayOf(width.toFloat(), height.toFloat(), 0f, 0f)
        )
    }

    override fun release() {
        lineDetector.release()
        recPath?.let(onnxRuntime::releaseModel)
        recPath = null
        vocab = null
    }
}

private const val REC_INPUT_NAME = "x"
private const val CTC_INPUT_HEIGHT = 48
private const val CTC_MIN_WIDTH = 16
private const val CTC_MAX_WIDTH = 1600
private const val PROB_MAX_THRESHOLD = 1.05f
private const val PROB_MIN_THRESHOLD = -0.05f

// PaddleOCR CTC convention: index 0 = blank, 1..N = dict lines, N+1 = space (ADR-0027).
private fun loadCtcVocab(dictPath: String): List<String>? = runCatching {
    val lines = File(dictPath).readLines(Charsets.UTF_8)
    if (lines.isEmpty()) {
        null
    } else {
        buildList<String>(lines.size + 2) {
            add("")
            addAll(lines)
            add(" ")
        }
    }
}.getOrNull()

private fun outputDimensions(shape: LongArray): Pair<Int, Int>? = when {
    shape.size >= 3 -> shape[1].toInt() to shape[2].toInt()
    shape.size == 2 -> shape[0].toInt() to shape[1].toInt()
    else -> null
}

private fun cropPixels(
    pixels: IntArray,
    stride: Int,
    left: Int,
    top: Int,
    width: Int,
    height: Int
): IntArray {
    val cropped = IntArray(width * height)
    for (y in 0 until height) {
        val srcOffset = (top + y) * stride + left
        pixels.copyInto(cropped, destinationOffset = y * width, startIndex = srcOffset, endIndex = srcOffset + width)
    }
    return cropped
}

/**
 * Rotates an ARGB [pixels] buffer of size [width] × [height] 90° counter-clockwise so vertical top-to-bottom text
 * becomes horizontal left-to-right text, returning the rotated pixels and `(newWidth, newHeight)`.
 */
internal fun rotate90Ccw(pixels: IntArray, width: Int, height: Int): Pair<IntArray, Pair<Int, Int>> {
    val outWidth = height
    val outHeight = width
    val rotated = IntArray(outWidth * outHeight)
    for (y in 0 until height) {
        val srcRow = y * width
        for (x in 0 until width) {
            rotated[(width - 1 - x) * outWidth + y] = pixels[srcRow + x]
        }
    }
    return rotated to (outWidth to outHeight)
}

/**
 * Resizes an ARGB line crop proportionally to height 48 with width clamped to `[16, 1600]`, converts RGB to BGR,
 * and normalizes `(byte / 255f - 0.5f) / 0.5f` in CHW `[1, 3, 48, nw]` layout for `PP-OCRv6_small_rec`.
 */
internal fun prepareCtcInput(pixels: IntArray, width: Int, height: Int): Pair<FloatArray, LongArray> {
    val targetHeight = CTC_INPUT_HEIGHT
    val targetWidth = (width * (targetHeight.toFloat() / maxOf(1, height)))
        .roundToInt()
        .coerceIn(CTC_MIN_WIDTH, CTC_MAX_WIDTH)
    val resized = if (targetWidth == width && targetHeight == height) {
        pixels
    } else {
        resizeRgb(pixels, width, height, targetWidth, targetHeight)
    }
    val plane = targetWidth * targetHeight
    val tensor = FloatArray(plane * 3)
    for (i in 0 until plane) {
        val pixel = resized[i]
        tensor[i] = ((pixel and 0xFF) / 255f - 0.5f) / 0.5f
        tensor[plane + i] = (((pixel shr 8) and 0xFF) / 255f - 0.5f) / 0.5f
        tensor[2 * plane + i] = (((pixel shr 16) and 0xFF) / 255f - 0.5f) / 0.5f
    }
    return tensor to longArrayOf(1L, 3L, targetHeight.toLong(), targetWidth.toLong())
}

/**
 * Greedy CTC decode over a flattened `[timeSteps, numClasses]` matrix: applies per-timestep softmax only when values
 * look like logits rather than probabilities, collapses consecutive repeats, drops blank index 0, maps indices in
 * `1 until vocab.size`, and returns the trimmed text paired with mean emitted-character probability (`0f` if none).
 */
internal fun decodeCtcGreedy(
    output: FloatArray,
    timeSteps: Int,
    numClasses: Int,
    vocab: List<String>
): Pair<String, Float> {
    val total = timeSteps * numClasses
    if (timeSteps <= 0 || numClasses <= 0 || output.size < total) return "" to 0f

    var minVal = Float.POSITIVE_INFINITY
    var maxVal = Float.NEGATIVE_INFINITY
    for (i in 0 until total) {
        val v = output[i]
        if (v < minVal) minVal = v
        if (v > maxVal) maxVal = v
    }
    val needsSoftmax = maxVal > PROB_MAX_THRESHOLD || minVal < PROB_MIN_THRESHOLD

    val text = StringBuilder()
    var probSum = 0.0
    var emitted = 0
    var prev = -1

    for (t in 0 until timeSteps) {
        val offset = t * numClasses
        var bestIdx = 0
        var bestVal = output[offset]
        for (c in 1 until numClasses) {
            val v = output[offset + c]
            if (v > bestVal) {
                bestVal = v
                bestIdx = c
            }
        }
        if (bestIdx != 0 && bestIdx != prev && bestIdx < vocab.size) {
            val prob = if (needsSoftmax) {
                softmaxMaxProb(output, offset, numClasses, bestVal)
            } else {
                bestVal
            }
            text.append(vocab[bestIdx])
            probSum += prob.toDouble()
            emitted++
        }
        prev = bestIdx
    }

    val meanProb = if (emitted > 0) (probSum / emitted).toFloat() else 0f
    return text.toString().trim() to meanProb
}

private fun softmaxMaxProb(output: FloatArray, offset: Int, numClasses: Int, maxVal: Float): Float {
    var sum = 0.0
    for (c in 0 until numClasses) {
        sum += exp((output[offset + c] - maxVal).toDouble())
    }
    return (1.0 / sum).toFloat()
}
