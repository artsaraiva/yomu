package com.yomu.app.translation

import com.yomu.core.Constants
import com.yomu.core.ReadingDirectionPreference
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingDirectionStoreTest {

    private val prefs = MapSharedPreferences()
    private val store = ReadingDirectionStore(prefs)

    @Test
    fun `nothing stored loads Auto`() {
        assertEquals(ReadingDirectionPreference.AUTO, store.load())
    }

    @Test
    fun `every saved preference loads back`() {
        ReadingDirectionPreference.entries.forEach { preference ->
            store.save(preference)

            assertEquals(preference, ReadingDirectionStore(prefs).load())
        }
    }

    @Test
    fun `the choice is kept under the reading-direction key`() {
        store.save(ReadingDirectionPreference.RIGHT_TO_LEFT)

        assertEquals("rtl", prefs.values[Constants.PREF_READING_DIRECTION])
    }

    @Test
    fun `an unknown or wrongly typed stored value loads Auto`() {
        prefs.values[Constants.PREF_READING_DIRECTION] = "bogus"
        assertEquals(ReadingDirectionPreference.AUTO, store.load())

        prefs.values[Constants.PREF_READING_DIRECTION] = 42
        assertEquals(ReadingDirectionPreference.AUTO, store.load())
    }
}
