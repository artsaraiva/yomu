package com.yomu.pipeline.bubble

import android.graphics.Bitmap
import com.yomu.ml.OnnxRuntime
import com.yomu.ml.OnnxRuntime.Detection
import kotlin.math.ceil

// On a tall screen the detector's 640 px square can reduce a short line to a handful of pixels.
// Keep enough context to recognise the balloon, while leaving it at least twice as large on each axis.
private const val CONTEXT_SCALE = 3
private const val MIN_CROP = 192
private const val MAX_BALLOON = 160

/**
 * A second look at one small, dark balloon the detector found without its text (#797). Try the most confident
 * eligible balloon only, so even a page of dark panels costs at most one more inference. Only accept text in
 * that balloon at the reader's threshold. The original detections and pixels stay untouched.
 */
internal fun recoverDarkBalloon(
    page: Bitmap,
    detections: List<Detection>,
    kept: List<KeptText>,
    threshold: Float,
    detect: (Bitmap) -> List<Detection>
): KeptText? {
    val balloon = detections.asSequence()
        .filter { it.label == OnnxRuntime.BALLOON_LABEL && it.confidence >= threshold }
        .filter { candidate -> kept.none { detectionIou(it.detection, candidate) > 0f } }
        .sortedByDescending { it.confidence }
        .firstOrNull { hasContrastingInk(page, it.bbox) } ?: return null

    val (left, top, right, bottom) = balloon.bbox
    val side = maxOf(MIN_CROP, ceil(maxOf(right - left, bottom - top) * CONTEXT_SCALE).toInt())
    val x = ((left + right - side) / 2).toInt().coerceIn(0, page.width - side)
    val y = ((top + bottom - side) / 2).toInt().coerceIn(0, page.height - side)
    val crop = Bitmap.createBitmap(page, x, y, side, side)
    val zoomed = try {
        detect(crop)
    } finally {
        crop.recycle()
    }
    // Neighbouring lettering often enters the context crop. Never replace or extend a first-pass read with it.
    val text = zoomed.asSequence()
        .filter { it.label == "text_bubble" && it.confidence >= threshold }
        .map { detection ->
            val (l, t, r, b) = detection.bbox
            detection.copy(bbox = floatArrayOf(l + x, t + y, r + x, b + y))
        }
        .filter { detectionContainedFraction(it, balloon) >= BubbleDetector.BALLOON_CONTAINMENT }
        .filter { candidate -> kept.none { detectionIou(it.detection, candidate) > 0f } }
        .maxByOrNull { it.confidence } ?: return null
    return KeptText(text, balloon.bbox)
}

/** Sample the middle half, clear of the border. Require a dark field and visible light strokes or black ink on red. */
private fun hasContrastingInk(page: Bitmap, box: FloatArray): Boolean {
    val (left, top, right, bottom) = box
    if (left < 0 || top < 0 || right > page.width || bottom > page.height) return false
    val longest = maxOf(right - left, bottom - top)
    val shorterSide = minOf(page.width, page.height)
    if (longest > MAX_BALLOON || maxOf(MIN_CROP.toFloat(), longest * CONTEXT_SCALE) * 2 > shorterSide) return false
    val width = ((right - left) / 2).toInt()
    val height = ((bottom - top) / 2).toInt()
    if (width < 4 || height < 4) return false

    val pixels = IntArray(width * height)
    page.getPixels(pixels, 0, width, (left + width / 2).toInt(), (top + height / 2).toInt(), width, height)
    if (pixels.count { luminance(it) < 128 } * 3 < pixels.size * 2) return false
    // A few isolated bright pixels on a solid fill can be compression noise.
    val strokes = maxOf(8, pixels.size / 50)
    if (pixels.count { luminance(it) >= 170 } >= strokes) return true
    val red = pixels.count { (it shr 16 and 255) >= 160 }
    return red * 2 > pixels.size && pixels.count { (it shr 16 and 255) < 70 } >= strokes
}
