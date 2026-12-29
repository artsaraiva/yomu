package com.yomu.pipeline.typesetting

import android.graphics.Paint
import android.graphics.Typeface
import com.yomu.pipeline.bubble.BalloonShape
import com.yomu.pipeline.bubble.RenderArea
import com.yomu.pipeline.translation.TranslatedBubble
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Lays translated text into bubbles. Sizes are in pixels of the captured page; [pixelsPerSp], the display's density,
 * turns the sp limits into them, so text is the same physical size on every screen. [fontSizeScale] is the reader's
 * text-size setting, applied on top of the limits.
 */
class Typesetter(var fontSizeScale: Float = 1.0f, internal val pixelsPerSp: Float = 1f) {

    companion object {
        private const val MIN_FONT_SP = 10f
        private const val MAX_FONT_SP = 14f
        private const val MIN_READER_SCALE = 0.5f
        private const val MAX_READER_SCALE = 2f
        // CJK punctuation, kana and ideographs all sit at or above U+3000.
        private const val CJK_START = 0x3000
        // An ellipse is the interior itself, not a box inside it, so its lines need less margin.
        private const val ELLIPSE_PADDING = 0.06f
        private const val MAX_BOX_GROWTH = 3f
        private const val GROWTH_STEP = 0.05f
        private const val ELLIPSIS = "\u2026"
        private val OCR_TOKEN_REGEX = Regex("""\[(CLS|SEP|PAD)\]""")
        private val WHITESPACE_REGEX = Regex("""\s+""")
    }

    private val paint = Paint().apply {
        isAntiAlias = true
        typeface = Typeface.DEFAULT
    }

    private val minFontSize: Float get() = MIN_FONT_SP * pixelsPerSp
    private val maxFontSize: Float get() = MAX_FONT_SP * pixelsPerSp
    private val readerScale: Float get() = fontSizeScale.coerceIn(MIN_READER_SCALE, MAX_READER_SCALE)

    /** Typesets each translation into its box on its own, as a plain rectangle. */
    fun typeset(
        translations: List<TranslatedBubble>,
        bubbleBounds: Map<Int, FloatArray>
    ): List<TypesetBubble> = translations.map { translation ->
        val box = bubbleBounds[translation.bubbleId] ?: floatArrayOf(0f, 0f, 100f, 50f)
        typesetRect(translation, LetteringRoom(RenderArea(box, null, box), pixelsPerSp), maxFontSize)
    }

    /**
     * Typesets [translation] into [area]: lines shaped to its balloon when that gives a larger font
     * than the rectangle, the rectangle otherwise. A bubble with room for more is held to what
     * [page] allows, so one page reads as one text size.
     */
    fun typeset(translation: TranslatedBubble, area: RenderArea, page: PageFontSizes = PageFontSizes()): TypesetBubble {
        val fit = typesetWithin(translation, area, maxFontSize)
        // A tiny ellipsis must not pull the rest of the page below the reader's minimum.
        val ceiling = page.ceilingFor(maxOf(minFontSize, fit.fontSize / readerScale))
        return if (fit.fontSize / readerScale <= ceiling) fit else typesetWithin(translation, area, ceiling)
    }

    /** The larger of the rectangle and the shaped lines, neither above [ceiling] before the reader's scale. */
    private fun typesetWithin(translation: TranslatedBubble, area: RenderArea, ceiling: Float): TypesetBubble {
        val room = LetteringRoom(area, pixelsPerSp)
        val rect = typesetRect(translation, room, ceiling)
        return largerFont(rect, room.shape?.let { typesetShaped(translation, it, area.glyphBox, ceiling) })
    }

    private fun typesetRect(translation: TranslatedBubble, room: LetteringRoom, ceiling: Float): TypesetBubble {
        val cleaned = cleanText(translation.translatedText)
        // A box narrower than its longest word at the smallest size is widened rather than breaking
        // the word letter by letter (a tall text box around vertical はい rendered "Y / e / s").
        val searchWidth = minOf(room.maxWidth, maxOf(room.width, longestWordWidth(cleaned, minFontSize)))
        val fontSize = calculateFontSize(cleaned, searchWidth, room.height, ceiling) * readerScale
        // The reader's scale can push a word past the searched width, so widen to the final size too.
        val fitWidth = minOf(room.maxWidth, maxOf(searchWidth, longestWordWidth(cleaned, fontSize)))
        val growth = growthFor(cleaned, fontSize, fitWidth, room)
        val maxWidth = minOf(room.maxWidth, fitWidth * growth)
        val maxHeight = minOf(room.maxHeight, room.height * growth)
        val lines = fitLines(wrapText(cleaned, maxWidth, fontSize), fontSize, maxWidth, maxHeight)
        val textHeight = lineHeight(fontSize) * lines.size
        // The widest line may be much shorter than the wrap width, especially once the last is cut.
        paint.textSize = fontSize
        val usedWidth = lines.maxOfOrNull { paint.measureText(it) } ?: 0f
        // A single character or one line can still exceed the available space between neighbors.
        // Fit just the marker there. The bubble card always keeps the complete translation.
        if (usedWidth > room.maxWidth || textHeight > room.maxHeight) {
            val scale = minOf(1f, room.maxWidth / paint.measureText(ELLIPSIS), room.maxHeight / lineHeight(fontSize))
            paint.textSize = fontSize * scale
            val marker = room.grownBounds(paint.measureText(ELLIPSIS), lineHeight(paint.textSize))
            return TypesetBubble(
                translation.bubbleId, cleaned, translation.originalText, paint.textSize, listOf(ELLIPSIS),
                marker, grown = marker !== room.bounds
            )
        }
        val box = room.grownBounds(usedWidth, textHeight)

        return TypesetBubble(
            bubbleId = translation.bubbleId,
            translatedText = cleaned,
            originalText = translation.originalText,
            fontSize = fontSize,
            textLines = lines,
            boundingBox = box,
            grown = box !== room.bounds
        )
    }

    /**
     * Lines inside [shape]: an ellipse gives each line the chord at its band's outer edge, a
     * rectangle its full padded width. Font sizes go from the largest down and, per size, line
     * counts from one up; the first fit wins. Null when nothing fits at the smallest size.
     */
    private fun typesetShaped(
        translation: TranslatedBubble,
        shape: BalloonShape,
        coverBox: FloatArray,
        ceiling: Float
    ): TypesetBubble? {
        val cleaned = cleanText(translation.translatedText)
        if (cleaned.isEmpty()) return null
        val bounds = shape.bounds
        val pad = if (shape.ellipse) ELLIPSE_PADDING else PADDING
        val a = (bounds[2] - bounds[0]) / 2f * (1 - pad * 2)
        val b = (bounds[3] - bounds[1]) / 2f * (1 - pad * 2)
        // Sizes are final sizes, the reader's scale already applied, so the lines are measured as drawn.
        val smallest = minFontSize * readerScale
        var size = ceiling * readerScale
        while (size >= smallest) {
            val lh = lineHeight(size)
            for (n in 1..(2 * b / lh).toInt()) {
                val widths = FloatArray(n) { i ->
                    if (!shape.ellipse) return@FloatArray 2 * a
                    val top = -n * lh / 2f + i * lh
                    val d = maxOf(abs(top), abs(top + lh))
                    if (d >= b) 0f else 2 * a * sqrt(1 - (d / b) * (d / b))
                }
                val lines = wrapInto(cleaned, widths, size) ?: continue
                return TypesetBubble(
                    bubbleId = translation.bubbleId,
                    translatedText = cleaned,
                    originalText = translation.originalText,
                    fontSize = size,
                    textLines = lines,
                    boundingBox = bounds,
                    shape = shape,
                    coverBox = coverBox
                )
            }
            size -= 1f
        }
        return null
    }

    /** Greedy wrap into exactly the given line widths; null when a word overruns its line or the lines run out. */
    private fun wrapInto(text: String, widths: FloatArray, fontSize: Float): List<String>? {
        paint.textSize = fontSize
        val lines = mutableListOf<String>()
        var current = ""
        for (word in text.split(" ")) {
            val test = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(test) <= widths[lines.size]) {
                current = test
                continue
            }
            if (current.isEmpty()) return null
            lines.add(current)
            if (lines.size >= widths.size || paint.measureText(word) > widths[lines.size]) return null
            current = word
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }

    private fun cleanText(text: String): String =
        OCR_TOKEN_REGEX.replace(text, "")
            .let { WHITESPACE_REGEX.replace(it.trim(), " ") }

    /** The largest size up to [ceiling] the text fits the box at, the smallest size when none does. */
    private fun calculateFontSize(text: String, maxWidth: Float, maxHeight: Float, ceiling: Float): Float {
        fun fits(size: Float): Boolean =
            lineHeight(size) * wrapText(text, maxWidth, size).size <= maxHeight && longestWordWidth(text, size) <= maxWidth

        if (fits(ceiling)) return ceiling
        var low = minFontSize
        var high = ceiling
        var bestSize = minFontSize

        while (low <= high) {
            val mid = (low + high) / 2
            if (fits(mid)) {
                bestSize = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        return bestSize
    }

    private fun lineHeight(fontSize: Float): Float = fontSize * TypesetBubble.LINE_HEIGHT_RATIO

    // Japanese has no spaces and breaks anywhere, so untranslated source text (the per-bubble
    // fallback) is left to wrap by character instead of widening the box to one long line.
    private fun longestWordWidth(text: String, fontSize: Float): Float {
        paint.textSize = fontSize
        return text.split(" ")
            .filter { word -> word.none { it.code >= CJK_START } }
            .maxOfOrNull { paint.measureText(it) } ?: 0f
    }

    private fun wrapText(text: String, maxWidth: Float, fontSize: Float): List<String> {
        paint.textSize = fontSize
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var currentLine = StringBuilder()

        for (word in words) {
            if (paint.measureText(word) > maxWidth) {
                if (currentLine.isNotEmpty()) {
                    lines.add(currentLine.toString())
                    currentLine = StringBuilder()
                }
                var chunk = StringBuilder()
                for (ch in word) {
                    val test = chunk.toString() + ch
                    if (paint.measureText(test) <= maxWidth) {
                        chunk.append(ch)
                    } else {
                        if (chunk.isNotEmpty()) lines.add(chunk.toString())
                        chunk = StringBuilder(ch.toString())
                    }
                }
                if (chunk.isNotEmpty()) currentLine = chunk
            } else {
                val testLine = if (currentLine.isEmpty()) word else "$currentLine $word"
                if (paint.measureText(testLine) <= maxWidth) {
                    currentLine.append(if (currentLine.isNotEmpty()) " " else "").append(word)
                } else {
                    if (currentLine.isNotEmpty()) lines.add(currentLine.toString())
                    currentLine = StringBuilder(word)
                }
            }
        }

        if (currentLine.isNotEmpty()) lines.add(currentLine.toString())
        return lines
    }

    /**
     * How much a box grows, in width and height alike, for [text] to fit at [fontSize]: 1 when it already fits, at
     * most [MAX_BOX_GROWTH]. Growing both keeps the bubble's shape: a wide, short Korean or Chinese bubble grows wider
     * instead of into a tall column over the bubbles below it, and a tall Japanese one stays tall.
     */
    private fun growthFor(text: String, fontSize: Float, width: Float, room: LetteringRoom): Float {
        var growth = 1f
        while (growth < MAX_BOX_GROWTH) {
            val w = minOf(room.maxWidth, width * growth)
            val h = minOf(room.maxHeight, room.height * growth)
            if (w == room.maxWidth && h == room.maxHeight) return growth
            if (lineHeight(fontSize) * wrapText(text, w, fontSize).size <= h) return growth
            growth += GROWTH_STEP
        }
        return MAX_BOX_GROWTH
    }

    // Past the growth budget the cut is marked, so lost text is visible instead of silently dropped.
    private fun fitLines(
        lines: List<String>,
        fontSize: Float,
        maxWidth: Float,
        maxHeight: Float
    ): List<String> {
        val maxLines = maxOf(1, (maxHeight / lineHeight(fontSize)).toInt())
        if (lines.size <= maxLines) return lines
        return lines.take(maxLines).toMutableList().also {
            it[it.lastIndex] = ellipsize(it.last(), fontSize, maxWidth)
        }
    }

    private fun ellipsize(line: String, fontSize: Float, maxWidth: Float): String {
        paint.textSize = fontSize
        var kept = line.trimEnd()
        while (kept.isNotEmpty() && paint.measureText(kept + ELLIPSIS) > maxWidth) {
            kept = kept.dropLast(1).trimEnd()
        }
        return kept + ELLIPSIS
    }
}

/** [shaped] when its font is larger than [rect]'s, [rect] otherwise. */
internal fun largerFont(rect: TypesetBubble, shaped: TypesetBubble?): TypesetBubble =
    if (shaped != null && shaped.fontSize > rect.fontSize) shaped else rect
