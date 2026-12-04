package com.yomu.app.service

import com.yomu.app.translation.MapSharedPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoxEditHintStoreTest {

    private val prefs = MapSharedPreferences()
    private val store = BoxEditHintStore(prefs)

    @Test
    fun `the hint is due until the reader first opens a box for an edit`() {
        assertTrue(store.due())

        store.editOpened()

        assertFalse(BoxEditHintStore(prefs).due())
    }

    @Test
    fun `a wrongly typed stored value leaves the hint due`() {
        prefs.values[BoxEditHintStore.KEY] = "yes"

        assertTrue(store.due())
    }
}
