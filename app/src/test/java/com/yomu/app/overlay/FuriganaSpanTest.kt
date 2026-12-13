package com.yomu.app.overlay

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Spanned
import android.text.TextPaint
import android.text.style.LineHeightSpan
import android.view.View
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FuriganaSpanTest {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 60f }

    @Test
    fun `the span is as wide as its kanji, or its reading when that is wider`() {
        val narrow = FuriganaSpan("ひ").getSize(paint, "引", 0, 1, null)
        val wide = FuriganaSpan("ぎゅうにゅう").getSize(paint, "牛乳", 0, 2, null)

        assertEquals(paint.measureText("引"), narrow.toFloat(), 1f)
        assertEquals(paint.measureText("ぎゅうにゅう") / 2, wide.toFloat(), 1f)
        assertTrue(wide > paint.measureText("牛乳"))
    }

    @Test
    fun `the span's line rises by the reading's height so the reading has room above the kanji`() {
        val plain = paint.fontMetricsInt
        val metrics = Paint.FontMetricsInt()

        FuriganaSpan("ひ").getSize(paint, "引", 0, 1, metrics)

        val reading = TextPaint(paint).apply { textSize = paint.textSize * FuriganaSpan.READING_SCALE }.fontMetrics
        val room = reading.descent - reading.ascent
        assertEquals(plain.ascent - room, metrics.ascent.toFloat(), 1f)
        assertEquals(plain.top - room, metrics.top.toFloat(), 1f)
        assertEquals(plain.descent, metrics.descent)
    }

    @Test
    fun `a text with furigana spans its rubies and keeps every line as tall, ruby or not`() {
        val text = withFurigana("引き出しを開けた", listOf(Ruby(0, 1, "ひ"), Ruby(2, 3, "だ"), Ruby(5, 6, "あ")), paint) as Spanned

        val spans = text.getSpans(0, text.length, FuriganaSpan::class.java)
        assertEquals(listOf("ひ", "だ", "あ"), spans.map { it.reading })
        assertEquals(listOf(0, 2, 5), spans.map(text::getSpanStart))
        assertEquals(1, text.getSpans(0, text.length, LineHeightSpan::class.java).size)
    }

    @Test
    fun `a marked span draws its mark behind the kanji and reading, and an unmarked one draws none`() {
        fun corner(span: FuriganaSpan): Int {
            val bitmap = Bitmap.createBitmap(200, 120, Bitmap.Config.ARGB_8888)
            span.draw(Canvas(bitmap), "引", 0, 1, 0f, 0, 100, 120, paint)
            return bitmap.getPixel(1, 1)
        }

        assertEquals(Color.RED, corner(FuriganaSpan("ひ").apply { mark = Color.RED }))
        assertEquals(Color.TRANSPARENT, corner(FuriganaSpan("ひ")))
    }

    @Test
    fun `a text with no rubies is left plain`() {
        assertEquals("ルフィは来る", withFurigana("ルフィは来る", emptyList(), paint))
    }

    @Test
    fun `lines wrap with furigana and keep one height`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val view = TextView(activity).apply {
            textSize = 20f
            includeFontPadding = false
        }
        view.text = withFurigana("日本語を読む。".repeat(8), listOf(Ruby(0, 3, "にほんご")), view.paint)
        view.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        view.layout(0, 0, 400, view.measuredHeight)

        val layout = view.layout
        assertTrue(layout.lineCount > 2)
        val heights = (0 until layout.lineCount).map { layout.getLineBottom(it) - layout.getLineTop(it) }.toSet()
        assertEquals(1, heights.size)
    }
}
