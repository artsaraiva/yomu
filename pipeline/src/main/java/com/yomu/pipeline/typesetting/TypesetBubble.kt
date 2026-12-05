package com.yomu.pipeline.typesetting

import com.yomu.pipeline.bubble.BalloonShape

data class TypesetBubble(
    val bubbleId: Int,
    val translatedText: String,
    val originalText: String,
    val fontSize: Float,
    val textLines: List<String>,
    val boundingBox: FloatArray,
    // Opaque, so no stroke of the original shows through the patch.
    val backgroundColor: Int = 0xFFFFFFFF.toInt(),
    val textColor: Int = 0xFF000000.toInt(),
    /** The balloon interior the lines follow, null for a plain box; its bounds are [boundingBox]. */
    val shape: BalloonShape? = null,
    /** The glyph box, painted with [shape] so the Japanese stays hidden where an oval is narrower. */
    val coverBox: FloatArray? = null,
    /** [boundingBox] was enlarged past the area the text was given, to hold it at the smallest size. */
    val grown: Boolean = false
) {
    // Typesetting fits the box against this height, so rendering has to draw with it too.
    val lineHeight: Float get() = fontSize * LINE_HEIGHT_RATIO

    companion object {
        const val LINE_HEIGHT_RATIO = 1.5f
    }
}
