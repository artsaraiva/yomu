package com.yomu.app.service

import com.yomu.app.translation.MapSharedPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningModeStoreTest {

    private val prefs = MapSharedPreferences()
    private val store = LearningModeStore(prefs)

    @Test
    fun `nothing stored loads learning mode off`() {
        assertFalse(store.load())
    }

    @Test
    fun `switching learning mode on and off again is kept`() {
        store.save(true)
        assertTrue(LearningModeStore(prefs).load())

        store.save(false)
        assertFalse(LearningModeStore(prefs).load())
    }

    @Test
    fun `a wrongly typed stored value loads learning mode off`() {
        prefs.values[LearningModeStore.KEY] = "on"

        assertFalse(store.load())
    }
}
