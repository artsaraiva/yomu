package com.yomu.app

import android.content.ComponentName
import android.content.Context
import android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
import android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The keyboard shortens the app's screen instead of panning it, so ChromeContent keeps a screen clear of it and a
 * short screen's header turns to one row with Back still in view (#644). Panned, the header slid off the top.
 */
@RunWith(RobolectricTestRunner::class)
class KeyboardResizeTest {
    @Test
    fun `the keyboard resizes the app's window rather than panning it`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
        assertEquals(SOFT_INPUT_ADJUST_RESIZE, activity.softInputMode and SOFT_INPUT_MASK_ADJUST)
    }
}
