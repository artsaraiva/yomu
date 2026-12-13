package com.yomu.app.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class LanguageLabelsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `every source language reads as its English name in the default locale`() {
        SourceLanguage.entries.forEach { assertEquals(it.promptName, context.getString(it.label)) }
    }

    @Test
    fun `every target language reads as its English name in the default locale`() {
        TargetLanguage.entries.forEach { assertEquals(it.promptName, context.getString(it.label)) }
    }

    @Test
    fun `English writes a language name the same inside a sentence`() {
        SourceLanguage.entries.forEach { assertEquals(context.getString(it.label), context.getString(it.inlineLabel)) }
        TargetLanguage.entries.forEach { assertEquals(context.getString(it.label), context.getString(it.inlineLabel)) }
    }

    @Test
    @Config(qualifiers = "pt-rBR")
    fun `Brazilian Portuguese capitalizes a language name only when it stands alone`() {
        assertEquals("Japonês", context.getString(SourceLanguage.JAPANESE.label))
        assertEquals("japonês", context.getString(SourceLanguage.JAPANESE.inlineLabel))
    }
}
