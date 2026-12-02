package com.yomu.app.ui.settings

import com.yomu.app.service.AutoModeStore
import com.yomu.app.translation.MapSharedPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoModeViewModelTest {

    private val prefs = MapSharedPreferences()

    @Test
    fun `the switch opens on the stored value and a flip shows at once and is kept`() {
        val viewModel = AutoModeViewModel(prefs)
        assertFalse(viewModel.enabled.value)

        viewModel.setEnabled(true)

        assertTrue(viewModel.enabled.value)
        assertTrue(AutoModeStore(prefs).load())
    }

    /** The reading panel's switch and a failed page both write the stored value while Settings may be open (#573). */
    @Test
    fun `a change stored elsewhere shows at once in Settings`() {
        val viewModel = AutoModeViewModel(prefs)

        AutoModeStore(prefs).save(true)

        assertTrue(viewModel.enabled.value)
    }
}
