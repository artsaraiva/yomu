package com.yomu.app.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import com.yomu.core.Constants

fun Context.paperColors(): YomuColors {
    val preference = getSharedPreferences("yomu_prefs", Context.MODE_PRIVATE).getString(Constants.PREF_THEME, "system") ?: "system"
    val systemDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    return if (resolveThemeMode(preference, systemDark) == ThemeMode.Night) NightPaper else DayPaper
}

/** The overlay's paper: a raised sheet with an `ink-muted` outline, in [colors]. */
fun Context.paperBackground(colors: YomuColors = paperColors()): GradientDrawable = GradientDrawable().apply {
    cornerRadius = 20f * resources.displayMetrics.density
    setColor(colors.paperRaised)
    setStroke((resources.displayMetrics.density * 2).toInt().coerceAtLeast(1), colors.inkMuted)
}
