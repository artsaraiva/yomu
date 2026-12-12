package com.yomu.app.ui.settings

import com.yomu.app.translation.MapSharedPreferences
import com.yomu.app.translation.NameGlossaryStore
import com.yomu.app.translation.SourceLanguageStore
import com.yomu.core.GlossaryEntry
import com.yomu.core.SourceLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NameGlossaryViewModelTest {

    private val prefs = MapSharedPreferences()
    private val store = NameGlossaryStore(prefs)
    private val sourceLanguages = SourceLanguageStore(prefs)

    @Test
    fun `the screen opens on the stored glossary`() {
        store.save("ルフィ", "Luffy")

        assertEquals(listOf(GlossaryEntry("ルフィ", "Luffy")), NameGlossaryViewModel(store, sourceLanguages).entries.value)
    }

    @Test
    fun `saved and deleted entries show at once`() {
        val viewModel = NameGlossaryViewModel(store, sourceLanguages)

        viewModel.save("ルフィ", "Luffy", replacing = null)
        viewModel.save("ゾロ", "Zoro", replacing = null)
        viewModel.delete("ルフィ")

        assertEquals(listOf(GlossaryEntry("ゾロ", "Zoro")), viewModel.entries.value)
    }

    @Test
    fun `a name added from a bubble card shows once the screen is back`() {
        val viewModel = NameGlossaryViewModel(store, sourceLanguages)
        store.save("ルフィ", "Luffy")

        viewModel.refresh()

        assertEquals(listOf(GlossaryEntry("ルフィ", "Luffy")), viewModel.entries.value)
    }

    @Test
    fun `a refused entry reports it was not saved`() {
        assertFalse(NameGlossaryViewModel(store, sourceLanguages).save(" ", "Luffy", replacing = null))
    }

    @Test
    fun `the switch opens on the stored value and a flip shows at once with the entries kept`() {
        store.save("ルフィ", "Luffy")
        store.setEnabled(false)
        val viewModel = NameGlossaryViewModel(store, sourceLanguages)
        assertFalse(viewModel.enabled.value)

        viewModel.setEnabled(true)

        assertTrue(viewModel.enabled.value)
        assertTrue(NameGlossaryStore(prefs).isEnabled())
        assertEquals(listOf(GlossaryEntry("ルフィ", "Luffy")), viewModel.entries.value)
    }

    @Test
    fun `sourceLanguage opens on the stored value and refreshes when changed`() {
        sourceLanguages.save(SourceLanguage.KOREAN)
        val viewModel = NameGlossaryViewModel(store, sourceLanguages)
        assertEquals(SourceLanguage.KOREAN, viewModel.sourceLanguage.value)

        sourceLanguages.save(SourceLanguage.JAPANESE)
        viewModel.refresh()

        assertEquals(SourceLanguage.JAPANESE, viewModel.sourceLanguage.value)
    }
}
