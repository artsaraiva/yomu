package com.yomu.app.ui.theme

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.view.ContextThemeWrapper
import com.yomu.app.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The window Android draws before the first frame is the paper the first frame draws (#616). */
@RunWith(RobolectricTestRunner::class)
class WindowPaperTest {

    @Test
    fun `the window starts as day paper with dark bar icons`() {
        assertEquals(DayPaper.paper, windowBackground())
        assertTrue(lightStatusBar())
    }

    @Test
    @Config(qualifiers = "night")
    fun `the window starts as night paper with light bar icons in dark mode`() {
        assertEquals(NightPaper.paper, windowBackground())
        assertFalse(lightStatusBar())
    }

    private fun windowBackground(): Int = themed().obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground)).run {
        try { (getDrawable(0) as ColorDrawable).color } finally { recycle() }
    }

    private fun lightStatusBar(): Boolean = themed().obtainStyledAttributes(intArrayOf(android.R.attr.windowLightStatusBar)).run {
        try { getBoolean(0, false) } finally { recycle() }
    }

    private fun themed(): Context {
        val app = RuntimeEnvironment.getApplication()
        val activity = app.packageManager.getActivityInfo(
            android.content.ComponentName(app, MainActivity::class.java), PackageManager.GET_META_DATA
        )
        return ContextThemeWrapper(app, activity.themeResource)
    }
}
