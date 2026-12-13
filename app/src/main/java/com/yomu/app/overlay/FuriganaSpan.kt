package com.yomu.app.overlay

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Spannable
import android.text.SpannableString
import android.text.TextPaint
import android.text.style.LineHeightSpan
import android.text.style.ReplacementSpan
import androidx.annotation.ColorInt
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Draws its text, a run of kanji, with [reading] small above it (#713). `android.text` has no ruby span, so this one
 * takes the width of the wider of the two and raises its line by the reading's height. The run never breaks across lines,
 * which suits a run of kanji; the text around it wraps as before.
 */
internal class FuriganaSpan(val reading: String) : ReplacementSpan() {
    /**
     * The colour drawn behind the span when its word is selected (#714), transparent when it isn't. A background span
     * can't do this: `android.text` draws no character style over a replacement span.
     */
    @ColorInt
    var mark: Int = Color.TRANSPARENT

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) {
            paint.getFontMetricsInt(fm)
            val room = roomAbove(paint)
            fm.ascent -= room
            fm.top -= room
        }
        return ceil(max(paint.measureText(text, start, end), readingPaint(paint).measureText(reading))).toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val width = getSize(paint, text, start, end, null)
        if (mark != Color.TRANSPARENT) canvas.drawRect(x, top.toFloat(), x + width, bottom.toFloat(), Paint().apply { color = mark })
        canvas.drawText(text, start, end, x + (width - paint.measureText(text, start, end)) / 2, y.toFloat(), paint)
        val small = readingPaint(paint)
        canvas.drawText(reading, x + (width - small.measureText(reading)) / 2, y + paint.ascent() - small.descent(), small)
    }

    companion object {
        /** The reading's text size as a share of its kanji's. */
        const val READING_SCALE = 0.5f

        private fun readingPaint(paint: Paint) = TextPaint(paint).apply { textSize = paint.textSize * READING_SCALE }

        /** The height a reading takes above text drawn with [paint]. */
        fun roomAbove(paint: Paint): Int = readingPaint(paint).fontMetrics.let { ceil(it.descent - it.ascent).toInt() }
    }
}

/** Gives every line of a text with furigana the room a reading takes, so lines with and without them keep one rhythm. */
private class RubyLines(paint: Paint) : LineHeightSpan {
    private val tallest = Paint.FontMetricsInt().also { FuriganaSpan("").getSize(paint, "", 0, 0, it) }

    override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanstartv: Int, lineHeight: Int, fm: Paint.FontMetricsInt) {
        fm.ascent = min(fm.ascent, tallest.ascent)
        fm.top = min(fm.top, tallest.top)
    }
}

/**
 * [text] with each of [rubies] drawn as a [FuriganaSpan], for a view drawing with [paint]; [text] itself when there are
 * none, so a text without kanji is drawn exactly as before.
 */
internal fun withFurigana(text: String, rubies: List<Ruby>, paint: Paint): CharSequence {
    if (rubies.isEmpty()) return text
    return SpannableString(text).apply {
        rubies.forEach { setSpan(FuriganaSpan(it.reading), it.start, it.end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE) }
        setSpan(RubyLines(paint), 0, text.length, Spannable.SPAN_INCLUSIVE_INCLUSIVE)
    }
}
