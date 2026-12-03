package com.yomu.app.service

import com.yomu.app.translation.MapSharedPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShowAllModelsStoreTest {

    private val prefs = MapSharedPreferences()
    private val store = ShowAllModelsStore(prefs)

    @Test
    fun `nothing stored shows the short list`() {
        assertFalse(store.load())
    }

    @Test
    fun `showing all models stays on until turned off`() {
        store.save(true)
        assertTrue(ShowAllModelsStore(prefs).load())

        store.save(false)
        assertFalse(ShowAllModelsStore(prefs).load())
    }

    @Test
    fun `a wrongly typed stored value shows the short list`() {
        prefs.values[ShowAllModelsStore.KEY] = "on"

        assertFalse(store.load())
    }
}
