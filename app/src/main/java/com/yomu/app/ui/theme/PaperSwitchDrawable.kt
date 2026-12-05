package com.yomu.app.ui.theme

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils

/**
 * The one paper switch, for both worlds: `PaperSwitch` paints it on the app's screens and the reading panel's `Switch`
 * wears it as its track. Off is an outlined track with a small muted thumb; on is a track filled with ink and a larger
 * paper thumb at the other end, so the state shows in fill, side and size.
 */
class PaperSwitchDrawable(private val density: Float, colors: ControlColors) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    var colors: ControlColors = colors
        set(value) {
            field = value
            invalidateSelf()
        }

    /** How far the switch is towards on, from 0 to 1. A view's checked state sets it; a composable animates it. */
    var fraction: Float = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

    override fun getIntrinsicWidth(): Int = (PaperSwitchSpec.WIDTH * density).toInt()

    override fun getIntrinsicHeight(): Int = (PaperSwitchSpec.HEIGHT * density).toInt()

    override fun isStateful(): Boolean = true

    override fun onStateChange(state: IntArray): Boolean {
        val next = if (android.R.attr.state_checked in state) 1f else 0f
        if (next == fraction) return false
        fraction = next
        return true
    }

    override fun draw(canvas: Canvas) {
        val width = PaperSwitchSpec.WIDTH * density
        val height = PaperSwitchSpec.HEIGHT * density
        val left = bounds.exactCenterX() - width / 2
        val top = bounds.exactCenterY() - height / 2
        val outline = PaperSwitchSpec.OUTLINE * density
        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.blendARGB(colors.surface, colors.on, fraction)
        canvas.drawRoundRect(left, top, left + width, top + height, height / 2, height / 2, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = outline
        paint.color = ColorUtils.blendARGB(colors.off, colors.on, fraction)
        val inset = outline / 2
        canvas.drawRoundRect(left + inset, top + inset, left + width - inset, top + height - inset, height / 2 - inset, height / 2 - inset, paint)
        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.blendARGB(colors.off, colors.onMark, fraction)
        canvas.drawCircle(left + PaperSwitchSpec.thumbCenter(fraction) * density, top + height / 2, PaperSwitchSpec.thumbDiameter(fraction) * density / 2, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
