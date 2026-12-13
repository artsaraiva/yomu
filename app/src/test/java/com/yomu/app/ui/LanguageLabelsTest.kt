package com.yomu.app.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
}
