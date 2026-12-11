package com.yomu.pipeline.ocr

import android.graphics.Bitmap
import com.yomu.ml.OnnxRuntime
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One text line or vertical column found inside a bubble crop, in original crop pixels (`right` and `bottom`
 * exclusive). [vertical] is true when the box should be rotated 90° CCW before CTC line recognition.
 */
data class DetectedLine(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val vertical: Boolean
)

/** Preprocessed BGR ImageNet-normalized CHW tensor ready for `PP-OCRv6_tiny_det`. */
internal class DbInput(val width: Int, val height: Int, val tensor: FloatArray)

/**
 * Splits a bubble crop into ordered text lines using `PP-OCRv6_tiny_det` (ADR-0027) in pure Kotlin.
 * Handles both horizontal Simplified/Traditional rows (top-to-bottom, left-to-right) and vertical
 * Traditional print-manhua columns (right-to-left, flagging tall columns for 90° CCW rotation).
 */
class DbLineDetector(private val onnxRuntime: OnnxRuntime) {

    private var modelPath: String? = null

    /** Loads the DBNet ONNX graph at [detPath]; returns true only when loaded and ready. */
    fun load(detPath: String): Boolean {
        release()
        if (!onnxRuntime.loadModel(detPath)) return false
        modelPath = detPath
        if (!isLoaded()) {
            release()
            return false
        }
        return true
    }

    /** True when the DBNet graph is loaded in [onnxRuntime]. */
    fun isLoaded(): Boolean = modelPath?.let(onnxRuntime::isModelLoaded) == true

    /**
     * Detects text lines inside [crop] in reading order. Falls back to a single full-crop box when the model is not
     * loaded, inference fails, or no line box survives thresholding.
     */
    fun detectLines(crop: Bitmap): List<DetectedLine> {
        val width = crop.width
        val height = crop.height
        if (width <= 0 || height <= 0) return emptyList()
        val pixels = IntArray(width * height)
        crop.getPixels(pixels, 0, width, 0, 0, width, height)
        return detectLines(pixels, width, height)
    }

    /**
     * Detects text lines from ARGB [pixels] of size [width] × [height] in reading order. Falls back to a single
     * full-crop box when the model is not loaded, inference fails, or no line box survives thresholding.
     */
    fun detectLines(pixels: IntArray, width: Int, height: Int): List<DetectedLine> {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return emptyList()
        val path = modelPath
        if (path == null || !onnxRuntime.isModelLoaded(path)) {
            return listOf(fullCropLine(width, height))
        }
        val prepared = prepareDbInput(pixels, width, height)
        val output = onnxRuntime.runFloatTensor(
            modelPath = path,
            inputName = DB_INPUT_NAME,
            input = prepared.tensor,
            inputShape = longArrayOf(1L, 3L, prepared.height.toLong(), prepared.width.toLong())
        ) ?: return listOf(fullCropLine(width, height))
        val mapHeight = if (output.shape.size >= 4) output.shape[2].toInt() else prepared.height
        val mapWidth = if (output.shape.size >= 4) output.shape[3].toInt() else prepared.width
        return extractLines(output.data, mapWidth, mapHeight, width, height)
    }

    /** Releases the loaded DBNet graph from [onnxRuntime]. */
    fun release() {
        modelPath?.let(onnxRuntime::releaseModel)
        modelPath = null
    }
}

private const val DB_INPUT_NAME = "x"
internal const val DB_PAD = 12
private const val DB_MIN_SIDE = 128
private const val DB_MAX_SIDE = 960
private const val DB_STRIDE = 32
// PaddleOCR applies ImageNet mean/std directly to BGR channels in order (matching spike-434).
private const val MEAN_B = 0.485f
private const val MEAN_G = 0.456f
private const val MEAN_R = 0.406f
private const val STD_B = 0.229f
private const val STD_G = 0.224f
private const val STD_R = 0.225f
private const val PROB_THRESHOLD = 0.2f
private const val BOX_SCORE_THRESHOLD = 0.4f
private const val MIN_COMPONENT_AREA = 4
private const val MAX_COMPONENTS = 100
private const val UNCLIP_RATIO = 1.4f
private const val MIN_BOX_SIZE = 4
private const val VERTICAL_ASPECT_RATIO = 1.5f
private const val ROW_MERGE_RATIO = 0.55f

private val NEIGHBOR_DX = intArrayOf(-1, 0, 1, -1, 1, -1, 0, 1)
private val NEIGHBOR_DY = intArrayOf(-1, -1, -1, 0, 0, 1, 1, 1)

/** Computes the stride-32 target `(width, height)` for a crop padded by [pad] px on each side. */
internal fun dbTargetSize(origWidth: Int, origHeight: Int, pad: Int = DB_PAD): Pair<Int, Int> {
    val pw = origWidth + 2 * pad
    val ph = origHeight + 2 * pad
    var scale = 1f
    val minDim = minOf(ph, pw)
    if (minDim < DB_MIN_SIDE) scale = DB_MIN_SIDE.toFloat() / minDim
    if (maxOf(ph * scale, pw * scale) > DB_MAX_SIDE) scale = DB_MAX_SIDE.toFloat() / maxOf(ph, pw)
    val rw = maxOf(DB_STRIDE, (pw * scale / DB_STRIDE).roundToInt() * DB_STRIDE)
    val rh = maxOf(DB_STRIDE, (ph * scale / DB_STRIDE).roundToInt() * DB_STRIDE)
    return rw to rh
}

/**
 * Pads ARGB [pixels] by [pad] px with edge replication, resizes to [dbTargetSize], and writes BGR ImageNet-normalized
 * floats in CHW `[1, 3, rh, rw]` layout.
 */
internal fun prepareDbInput(pixels: IntArray, width: Int, height: Int, pad: Int = DB_PAD): DbInput {
    val pw = width + 2 * pad
    val ph = height + 2 * pad
    val padded = IntArray(pw * ph)
    for (y in 0 until ph) {
        val sy = (y - pad).coerceIn(0, height - 1) * width
        val rowOffset = y * pw
        for (x in 0 until pw) {
            padded[rowOffset + x] = pixels[sy + (x - pad).coerceIn(0, width - 1)]
        }
    }
    val (rw, rh) = dbTargetSize(width, height, pad)
    val resized = if (rw == pw && rh == ph) padded else resizeRgb(padded, pw, ph, rw, rh)
    val plane = rw * rh
    val tensor = FloatArray(plane * 3)
    for (i in 0 until plane) {
        val pixel = resized[i]
        tensor[i] = ((pixel and 0xFF) / 255f - MEAN_B) / STD_B
        tensor[plane + i] = (((pixel shr 8) and 0xFF) / 255f - MEAN_G) / STD_G
        tensor[2 * plane + i] = (((pixel shr 16) and 0xFF) / 255f - MEAN_R) / STD_R
    }
    return DbInput(rw, rh, tensor)
}

private class RawBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

private class HorizontalRow(val centerY: Float, val height: Int, val boxes: MutableList<RawBox>)

/**
 * Turns a DBNet probability map ([mapWidth] × [mapHeight]) into reading-order [DetectedLine]s in original crop
 * coordinates (`origWidth` × `origHeight`). Falls back to the full crop when no box survives.
 */
internal fun extractLines(
    probMap: FloatArray,
    mapWidth: Int,
    mapHeight: Int,
    origWidth: Int,
    origHeight: Int,
    pad: Int = DB_PAD
): List<DetectedLine> {
    if (origWidth <= 0 || origHeight <= 0) return emptyList()
    if (mapWidth <= 0 || mapHeight <= 0 || probMap.size < mapWidth * mapHeight) {
        return listOf(fullCropLine(origWidth, origHeight))
    }
    val boxes = extractBoxes(probMap, mapWidth, mapHeight, origWidth, origHeight, pad)
    if (boxes.isEmpty()) return listOf(fullCropLine(origWidth, origHeight))
    return sortLines(boxes)
}

private fun extractBoxes(
    probMap: FloatArray,
    mapWidth: Int,
    mapHeight: Int,
    origWidth: Int,
    origHeight: Int,
    pad: Int
): List<RawBox> {
    val total = mapWidth * mapHeight
    val visited = BooleanArray(total)
    val queue = IntArray(total)
    val scaleX = (origWidth + 2 * pad).toFloat() / mapWidth
    val scaleY = (origHeight + 2 * pad).toFloat() / mapHeight
    val boxes = mutableListOf<RawBox>()
    var components = 0

    for (start in 0 until total) {
        if (components >= MAX_COMPONENTS) break
        if (visited[start] || probMap[start] <= PROB_THRESHOLD) continue
        components++
        var head = 0
        var tail = 0
        visited[start] = true
        queue[tail++] = start
        var minX = start % mapWidth
        var maxX = minX
        var minY = start / mapWidth
        var maxY = minY
        var count = 0
        var probSum = 0.0

        while (head < tail) {
            val idx = queue[head++]
            val x = idx % mapWidth
            val y = idx / mapWidth
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
            count++
            probSum += probMap[idx].toDouble()
            for (d in NEIGHBOR_DX.indices) {
                val nx = x + NEIGHBOR_DX[d]
                val ny = y + NEIGHBOR_DY[d]
                if (nx in 0 until mapWidth && ny in 0 until mapHeight) {
                    val nIdx = ny * mapWidth + nx
                    if (!visited[nIdx] && probMap[nIdx] > PROB_THRESHOLD) {
                        visited[nIdx] = true
                        queue[tail++] = nIdx
                    }
                }
            }
        }
        if (count < MIN_COMPONENT_AREA || probSum / count < BOX_SCORE_THRESHOLD) continue
        expandAndMap(minX, minY, maxX, maxY, scaleX, scaleY, origWidth, origHeight, pad)?.let(boxes::add)
    }
    return boxes
}

@Suppress("LongParameterList")
private fun expandAndMap(
    minX: Int,
    minY: Int,
    maxX: Int,
    maxY: Int,
    scaleX: Float,
    scaleY: Float,
    origWidth: Int,
    origHeight: Int,
    pad: Int
): RawBox? {
    val bw = (maxX - minX + 1).toFloat()
    val bh = (maxY - minY + 1).toFloat()
    val dist = (bw * bh) * UNCLIP_RATIO / (2f * (bw + bh))
    val left = ((minX - dist) * scaleX - pad).roundToInt().coerceIn(0, origWidth)
    val top = ((minY - dist) * scaleY - pad).roundToInt().coerceIn(0, origHeight)
    val right = ((maxX + 1f + dist) * scaleX - pad).roundToInt().coerceIn(0, origWidth)
    val bottom = ((maxY + 1f + dist) * scaleY - pad).roundToInt().coerceIn(0, origHeight)
    return if (right - left >= MIN_BOX_SIZE && bottom - top >= MIN_BOX_SIZE) RawBox(left, top, right, bottom) else null
}

private fun sortLines(boxes: List<RawBox>): List<DetectedLine> {
    val vertVotes = boxes.count { isVertical(it.width, it.height) }
    if (vertVotes > boxes.size / 2) {
        return boxes
            .sortedWith(compareByDescending<RawBox> { it.left + it.right }.thenBy { it.top })
            .map { DetectedLine(it.left, it.top, it.right, it.bottom, isVertical(it.width, it.height)) }
    }
    val byY = boxes.sortedBy { it.top + it.bottom }
    val rows = mutableListOf<HorizontalRow>()
    for (box in byY) {
        val cy = (box.top + box.bottom) / 2f
        val prev = rows.lastOrNull()
        if (prev != null && abs(cy - prev.centerY) < ROW_MERGE_RATIO * maxOf(box.height, prev.height)) {
            prev.boxes += box
        } else {
            rows += HorizontalRow(cy, box.height, mutableListOf(box))
        }
    }
    return rows.flatMap { row ->
        row.boxes.sortedBy { it.left }.map { DetectedLine(it.left, it.top, it.right, it.bottom, vertical = false) }
    }
}

private fun fullCropLine(width: Int, height: Int): DetectedLine =
    DetectedLine(0, 0, width, height, isVertical(width, height))

private fun isVertical(width: Int, height: Int): Boolean = height > VERTICAL_ASPECT_RATIO * width
