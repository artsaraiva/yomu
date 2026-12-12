package com.yomu.app.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.core.SourceLanguage
import com.yomu.core.learning.Dictionary
import com.yomu.core.learning.DictionaryEntry
import com.yomu.core.learning.Word
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Learning mode's bindings cost nothing until a breakdown is asked for. */
@RunWith(RobolectricTestRunner::class)
class LearningModuleTest {
    @Test
    fun `the dictionary opens nothing when provided`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        LearningModule.provideDictionary(context)

        assertTrue(File(context.noBackupFilesDir, "jmdict").list().isNullOrEmpty())
    }

    @Test
    fun `the word breakdown looks nothing up for other languages`() = runTest {
        val looked = mutableListOf<String>()
        val dictionary = object : Dictionary {
            override suspend fun lookup(form: String): List<DictionaryEntry> {
                looked += form
                return emptyList()
            }
        }

        val words = LearningModule.provideWordBreakdown(dictionary).breakDown("오늘", SourceLanguage.KOREAN)

        assertEquals(emptyList<Word>(), words)
        assertEquals(emptyList<String>(), looked)
    }
}
