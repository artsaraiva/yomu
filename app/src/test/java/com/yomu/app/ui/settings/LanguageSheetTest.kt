package com.yomu.app.ui.settings

import com.yomu.core.TargetLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageSheetTest {
    @Test
    fun `the language reads as Japanese into the target language`() {
        assertEquals("Japanese → English", languageLabel(TargetLanguage.ENGLISH))
        assertEquals("Japanese → Brazilian Portuguese", languageLabel(TargetLanguage.BRAZILIAN_PORTUGUESE))
    }
}
