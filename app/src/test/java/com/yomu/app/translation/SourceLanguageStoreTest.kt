package com.yomu.app.translation

import com.yomu.core.Constants
import com.yomu.core.SourceLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class SourceLanguageStoreTest {

    private val prefs = MapSharedPreferences()
    private val store = SourceLanguageStore(prefs)

    @Test
    fun `nothing stored loads Japanese`() {
        assertEquals(SourceLanguage.JAPANESE, store.load())
    }

    @Test
    fun `every saved language loads back`() {
        SourceLanguage.entries.forEach { language ->
            store.save(language)

            assertEquals(language, SourceLanguageStore(prefs).load())
        }
    }

    @Test
    fun `the choice is kept under the source-language key`() {
        store.save(SourceLanguage.KOREAN)

        assertEquals("ko", prefs.values[Constants.PREF_SOURCE_LANGUAGE])
    }

    @Test
    fun `an unknown or wrongly typed stored value loads Japanese`() {
        prefs.values[Constants.PREF_SOURCE_LANGUAGE] = "en"
        assertEquals(SourceLanguage.JAPANESE, store.load())

        prefs.values[Constants.PREF_SOURCE_LANGUAGE] = 3
        assertEquals(SourceLanguage.JAPANESE, store.load())
    }
}
