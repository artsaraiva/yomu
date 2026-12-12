package com.yomu.learning

import com.yomu.core.learning.DictionaryTag
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Lookups on a database built by the build's own converter from a few real JMdict entries. */
@RunWith(RobolectricTestRunner::class)
class JmdictDictionaryTest {
    private var opened = 0
    private val fixture = File(System.getProperty("jmdict.fixture").orEmpty())

    private fun TestScope.dictionary() = JmdictDictionary({ opened++; fixture }, StandardTestDispatcher(testScheduler))

    @Test
    fun `a written form finds its entry with readings and senses`() = runTest {
        val entry = dictionary().lookup("食べる").single()

        assertEquals(1358280L, entry.id)
        assertEquals(listOf("たべる"), entry.readings)
        assertTrue(entry.common)
        assertEquals(listOf("to eat"), entry.senses.first().glosses)
        assertEquals(
            listOf(DictionaryTag("v1", "Ichidan verb"), DictionaryTag("vt", "transitive verb")),
            entry.senses.first().partsOfSpeech
        )
    }

    @Test
    fun `a reading finds the same entry`() = runTest {
        assertEquals(listOf(1358280L), dictionary().lookup("たべる").map { it.id })
    }

    @Test
    fun `common entries come first`() = runTest {
        val entries = dictionary().lookup("機関")

        assertEquals(listOf(1220870L, 1003010L), entries.map { it.id })
        assertEquals(listOf(true, false), entries.map { it.common })
    }

    @Test
    fun `usage labels come with the sense`() = runTest {
        val trick = dictionary().lookup("からくり").single()

        assertEquals(listOf("uk"), trick.senses.first().labels.map { it.code })
    }

    @Test
    fun `a search-only spelling finds the entry but is not shown`() = runTest {
        val entry = dictionary().lookup("アッという間に").single()

        assertEquals(listOf("あっという間に", "あっと言う間に"), entry.kanji)
        assertFalse("アッという間に" in entry.kanji)
    }

    @Test
    fun `a form the dictionary lacks finds nothing`() = runTest {
        assertEquals(emptyList<Long>(), dictionary().lookup("ヨム語").map { it.id })
    }

    @Test
    fun `the database is opened once for many lookups`() = runTest {
        val dictionary = dictionary()

        dictionary.lookup("今日")
        dictionary.lookup("きょう")

        assertEquals(1, opened)
    }
}
