package com.yomu.app.export

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.core.learning.Sense
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Sending saved words to AnkiDroid (#717), against a fake AnkiDroid. */
@RunWith(RobolectricTestRunner::class)
class AnkiSenderTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val anki = FakeAnkiDroid()
    private val sender = AnkiSender(anki)

    @Test
    fun `without AnkiDroid nothing is sent`() = runTest {
        anki.installed = false

        assertEquals(AnkiSend.NoAnkiDroid, sender.send(listOf(READ)))
        assertTrue(anki.notes.isEmpty())
    }

    @Test
    fun `without the permission it asks for it and sends nothing`() = runTest {
        anki.permitted = false

        assertEquals(AnkiSend.NeedsPermission, sender.send(listOf(READ)))
        assertTrue(anki.notes.isEmpty())
    }

    @Test
    fun `AnkiDroid refusing the call for want of the permission asks for it`() = runTest {
        anki.securityException = true

        assertEquals(AnkiSend.NeedsPermission, sender.send(listOf(READ)))
    }

    @Test
    fun `the first send makes the Yomu deck and note type, then adds every word`() = runTest {
        val result = sender.send(listOf(READ, BOOK))

        assertEquals(AnkiSend.Sent(added = 2, skipped = 0), result)
        assertEquals(mapOf(1L to "Default", 2L to "Yomu"), anki.decks)
        assertEquals(listOf(YOMU_NOTE_TYPE), anki.noteTypes.values.toList())
        assertEquals(listOf("読む", "本"), anki.notes.map { it.fields[0] })
        assertTrue(anki.notes.all { it.deckId == 2L && it.tags == setOf("yomu") })
    }

    @Test
    fun `a note carries the word, reading, meanings, sentence and translation as HTML`() = runTest {
        sender.send(listOf(READ.copy(translation = "I read <it>.")))

        assertEquals(
            listOf("読む", "よむ", "1. to read; to recite<br>2. to count", "本を読んだ。", "I read &lt;it&gt;."),
            anki.notes.single().fields
        )
    }

    @Test
    fun `sending again finds the deck and note type by name and skips words already there`() = runTest {
        sender.send(listOf(READ))

        val result = sender.send(listOf(READ, BOOK))

        assertEquals(AnkiSend.Sent(added = 1, skipped = 1), result)
        assertEquals(2, anki.decks.size)
        assertEquals(1, anki.noteTypes.size)
        assertEquals(listOf("読む", "本"), anki.notes.map { it.fields[0] })
    }

    @Test
    fun `two saved words with the same first field add one note`() = runTest {
        val result = sender.send(listOf(READ, READ.copy(reading = "どく")))

        assertEquals(AnkiSend.Sent(added = 1, skipped = 1), result)
    }

    @Test
    fun `nothing new to add makes no call to add notes`() = runTest {
        sender.send(listOf(READ))
        anki.addCalls = 0

        assertEquals(AnkiSend.Sent(added = 0, skipped = 1), sender.send(listOf(READ)))
        assertEquals(0, anki.addCalls)
    }

    @Test
    fun `AnkiDroid failing to make the deck is a failure`() = runTest {
        anki.canAddDeck = false

        assertEquals(AnkiSend.Failed, sender.send(listOf(READ)))
    }

    @Test
    fun `AnkiDroid throwing while adding is a failure`() = runTest {
        anki.failAdding = true

        assertEquals(AnkiSend.Failed, sender.send(listOf(READ)))
    }

    @Test
    fun `each result has a message, and every one but success offers the file`() {
        assertEquals("Added 2 words to the Yomu deck in AnkiDroid.", ankiSendMessage(resources, AnkiSend.Sent(2, 0)))
        assertEquals("Added 1 word to the Yomu deck in AnkiDroid. 3 were already there.", ankiSendMessage(resources, AnkiSend.Sent(1, 3)))
        assertEquals("That word was already in AnkiDroid.", ankiSendMessage(resources, AnkiSend.Sent(0, 1)))
        assertEquals("All 4 words were already in AnkiDroid.", ankiSendMessage(resources, AnkiSend.Sent(0, 4)))
        assertTrue(ankiSendMessage(resources, AnkiSend.NoAnkiDroid).startsWith("AnkiDroid isn't installed."))
        assertTrue(ankiSendMessage(resources, AnkiSend.Refused).startsWith("Without AnkiDroid's permission"))
        assertTrue(ankiSendMessage(resources, AnkiSend.Failed).startsWith("AnkiDroid couldn't add the words."))
        assertEquals(false, AnkiSend.Sent(1, 0).offersFile)
        assertTrue(listOf(AnkiSend.NoAnkiDroid, AnkiSend.Refused, AnkiSend.Failed).all { it.offersFile })
    }

    private data class Note(val noteTypeId: Long, val deckId: Long, val fields: List<String>, val tags: Set<String>)

    private class FakeAnkiDroid : AnkiDroid {
        var installed = true
        var permitted = true
        var securityException = false
        var canAddDeck = true
        var failAdding = false
        var addCalls = 0
        val decks = mutableMapOf(1L to "Default")
        val noteTypes = mutableMapOf<Long, AnkiNoteType>()
        val notes = mutableListOf<Note>()

        override fun isInstalled() = installed
        override fun hasPermission() = permitted
        override suspend fun decks(): Map<Long, String> {
            if (securityException) throw SecurityException("Permission not granted")
            return decks.toMap()
        }
        override suspend fun addDeck(name: String): Long? =
            if (canAddDeck) (decks.keys.max() + 1).also { decks[it] = name } else null
        override suspend fun noteTypes(): Map<Long, String> = noteTypes.mapValues { it.value.name }
        override suspend fun addNoteType(type: AnkiNoteType, deckId: Long): Long =
            (100L + noteTypes.size).also { noteTypes[it] = type }
        override suspend fun firstFieldsInAnki(noteTypeId: Long, firstFields: List<String>): Set<String> =
            notes.filter { it.noteTypeId == noteTypeId }.map { it.fields[0] }.filter { it in firstFields }.toSet()
        override suspend fun addNotes(noteTypeId: Long, deckId: Long, notes: List<List<String>>, tags: Set<String>): Int {
            addCalls++
            if (failAdding) throw IllegalStateException("collection closed")
            this.notes += notes.map { Note(noteTypeId, deckId, it, tags) }
            return notes.size
        }
    }

    private companion object {
        val READ = SavedWordEntity(
            "読む", "よむ",
            listOf(Sense(listOf("to read", "to recite"), emptyList()), Sense(listOf("to count"), emptyList())),
            1467640, "本を読んだ。", "I read a book.", "ja", 2
        )
        val BOOK = SavedWordEntity(
            "本", "ほん", listOf(Sense(listOf("book"), emptyList())), 1522150, "本がある。", "There is a book.", "ja", 1
        )
    }
}
