package com.yomu.app.ui.settings

import com.yomu.app.service.LearningModeStore
import com.yomu.app.translation.MapSharedPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningModeViewModelTest {

    private val prefs = MapSharedPreferences()

    @Test
    fun `the switch opens off and a flip shows at once and is kept`() {
        val viewModel = LearningModeViewModel(prefs)
        assertFalse(viewModel.enabled.value)

        viewModel.setEnabled(true)

        assertTrue(viewModel.enabled.value)
        assertTrue(LearningModeStore(prefs).load())
    }
}
