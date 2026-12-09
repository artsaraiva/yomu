package com.yomu.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.widget.Button
import com.yomu.app.ui.theme.overlayShadow
import com.yomu.app.ui.theme.paperColors
import com.yomu.app.ui.theme.shadow

/** What the kept box's "×" tells a screen reader it does (#627), in the words of the reading panel's row that does the same. */
internal const val LET_GO_OF_BOX = "Stop translating part of the screen"

/**
 * The paper "×" that lets a kept box go (#627): a disc of [radius] in raised paper with the ink-muted outline and the
 * hard shadow every overlay control wears, an ink cross on it, centred in a view that is the whole of its touch target.
 * A tap, or a screen reader's click, calls [onRemove].
 */
@SuppressLint("ViewConstructor")
internal class KeptBoxRemoveHandle(context: Context, private val radius: Float, onRemove: () -> Unit) : View(context) {
    private val density = resources.displayMetrics.density
    private val shadow = context.overlayShadow()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = OUTLINE_DP * density
    }
    private val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = CROSS_DP * density
        strokeCap = Paint.Cap.ROUND
    }

    init {
        contentDescription = LET_GO_OF_BOX
        setOnClickListener { onRemove() }
    }

    // A screen reader says "button", which is what a tap on it is.
    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onDraw(canvas: Canvas) {
        val colors = context.paperColors()
        val centreX = width / 2f
        val centreY = height / 2f
        // The outline's outer edge is the disc's, so nothing reaches past the radius.
        val outlineMiddle = radius - OUTLINE_DP * density / 2
        fill.color = colors.shadow
        canvas.drawCircle(centreX + shadow.x, centreY + shadow.y, radius, fill)
        fill.color = colors.paperRaised
        canvas.drawCircle(centreX, centreY, outlineMiddle, fill)
        edge.color = colors.inkMuted
        canvas.drawCircle(centreX, centreY, outlineMiddle, edge)
        cross.color = colors.ink
        val arm = ARM_DP * density
        canvas.drawLine(centreX - arm, centreY - arm, centreX + arm, centreY + arm, cross)
        canvas.drawLine(centreX - arm, centreY + arm, centreX + arm, centreY - arm, cross)
    }

    private companion object {
        const val OUTLINE_DP = 2f
        const val CROSS_DP = 2f
        const val ARM_DP = 4f
    }
}
