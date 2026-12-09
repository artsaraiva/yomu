package com.yomu.app.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import com.yomu.core.Constants
import kotlin.math.roundToInt

fun Context.paperColors(): YomuColors {
    val preference = getSharedPreferences("yomu_prefs", Context.MODE_PRIVATE).getString(Constants.PREF_THEME, "system") ?: "system"
    val systemDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    return if (resolveThemeMode(preference, systemDark) == ThemeMode.Night) NightPaper else DayPaper
}

/** The overlay's paper: a raised sheet with an `ink-muted` outline, in [colors]. It casts no shadow of its own. */
fun Context.paperBackground(colors: YomuColors = paperColors()): GradientDrawable = GradientDrawable().apply {
    cornerRadius = PAPER_CORNER_DP * resources.displayMetrics.density
    setColor(colors.paperRaised)
    setStroke((resources.displayMetrics.density * 2).toInt().coerceAtLeast(1), colors.inkMuted)
}

/**
 * How far, in pixels, an overlay control's shadow lies right ([Point.x]) and down ([Point.y]) of its paper: the
 * [PaperElevation.OverlayControl] level, kept small so the control never hides more of the manga than it must.
 */
fun Context.overlayShadow(): Point {
    val density = resources.displayMetrics.density
    val level = PaperElevation.OverlayControl
    return Point((level.shadowX * density).roundToInt(), (level.shadowY * density).roundToInt())
}

/**
 * An overlay control's paper over the manga: [paperBackground] with its hard shadow, with no blur, below and right of
 * it. Both lie inside the view's bounds, so the paper is [overlayShadow] smaller than the view and its window needs no
 * room around it.
 */
fun Context.overlayControlPaper(colors: YomuColors = paperColors()): LayerDrawable = lifted(paperBackground(colors), colors.shadow)

/**
 * A paper button in the overlay, raised like [overlayControlPaper] while it can be tapped. Pressed, it loses
 * its shadow; disabled, it lies flat: no fill and a thinner `edge` outline, so its state shows in its shape as well as
 * in the `ink-muted` label its caller gives it.
 */
fun Context.paperButtonBackground(colors: YomuColors = paperColors()): StateListDrawable {
    val flat = paperBackground(colors).apply {
        setColor(Color.TRANSPARENT)
        setStroke(resources.displayMetrics.density.toInt().coerceAtLeast(1), colors.edge)
    }
    return StateListDrawable().apply {
        addState(intArrayOf(-android.R.attr.state_enabled), lifted(flat, Color.TRANSPARENT))
        addState(intArrayOf(android.R.attr.state_pressed), lifted(paperBackground(colors), Color.TRANSPARENT))
        addState(intArrayOf(), overlayControlPaper(colors))
    }
}

/** [paper] over a [shadow]-coloured copy of its shape, each taking the view's bounds less [overlayShadow] on one side. */
private fun Context.lifted(paper: GradientDrawable, shadow: Int): LayerDrawable {
    val offset = overlayShadow()
    val under = GradientDrawable().apply {
        cornerRadius = PAPER_CORNER_DP * resources.displayMetrics.density
        setColor(shadow)
    }
    return LayerDrawable(arrayOf(under, paper)).apply {
        setLayerInset(0, offset.x, offset.y, 0, 0)
        setLayerInset(1, 0, 0, offset.x, offset.y)
    }
}

private const val PAPER_CORNER_DP = 20f
