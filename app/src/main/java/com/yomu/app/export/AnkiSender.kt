package com.yomu.app.export

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.app.db.entities.SavedWordEntity
import javax.inject.Inject

/** What came of sending saved words to AnkiDroid. */
sealed interface AnkiSend {
    /** Whether the Saved words screen offers the Anki file instead. */
    val offersFile: Boolean get() = true

    /** AnkiDroid added [added] notes and skipped [skipped] words it already had. */
    data class Sent(val added: Int, val skipped: Int) : AnkiSend {
        override val offersFile get() = false
    }

    /** AnkiDroid isn't installed. */
    data object NoAnkiDroid : AnkiSend

    /** Android hasn't granted AnkiDroid's permission yet: the screen asks for it, then sends again. */
    data object NeedsPermission : AnkiSend

    /** The reader refused AnkiDroid's permission. */
    data object Refused : AnkiSend

    /** AnkiDroid couldn't make the deck or note type, or add the notes. */
    data object Failed : AnkiSend
}

/**
 * Sends saved words to AnkiDroid (#717): into the Yomu deck as notes of the Yomu note type, making either the first time
 * and finding it again by name after. A word whose first field AnkiDroid already has is skipped, so sending twice adds
 * nothing new.
 */
class AnkiSender @Inject constructor(private val anki: AnkiDroid) {

    /** Sends [words] and says what came of it. */
    @Suppress("TooGenericExceptionCaught") // AnkiDroid's provider throws whatever its collection does.
    suspend fun send(words: List<SavedWordEntity>): AnkiSend {
        if (!anki.isInstalled()) return AnkiSend.NoAnkiDroid
        if (!anki.hasPermission()) return AnkiSend.NeedsPermission
        return try {
            add(words)
        } catch (_: SecurityException) {
            AnkiSend.NeedsPermission
        } catch (_: RuntimeException) {
            AnkiSend.Failed
        }
    }

    private suspend fun add(words: List<SavedWordEntity>): AnkiSend {
        val deckId = anki.decks().idOf(ANKI_DECK) ?: anki.addDeck(ANKI_DECK) ?: return AnkiSend.Failed
        val noteTypeId = anki.noteTypes().idOf(YOMU_NOTE_TYPE.name) ?: anki.addNoteType(YOMU_NOTE_TYPE, deckId) ?: return AnkiSend.Failed
        val notes = words.map(::ankiNoteFields)
        val inAnki = anki.firstFieldsInAnki(noteTypeId, notes.map { it.first() }.distinct())
        val fresh = notes.filterNot { it.first() in inAnki }.distinctBy { it.first() }
        val added = if (fresh.isEmpty()) 0 else anki.addNotes(noteTypeId, deckId, fresh, setOf(ANKI_TAG))
        return AnkiSend.Sent(added, words.size - added)
    }

    private fun Map<Long, String>.idOf(name: String): Long? = entries.firstOrNull { it.value == name }?.key
}

/** [word]'s fields for [YOMU_NOTE_TYPE], in its order, as Anki HTML. */
fun ankiNoteFields(word: SavedWordEntity): List<String> = listOf(
    ankiHtml(word.dictionaryForm),
    ankiHtml(word.reading),
    ankiMeanings(word.senses),
    ankiHtml(word.sentence),
    ankiHtml(word.translation)
)

/** What the Saved words screen tells the reader about [result]. */
fun ankiSendMessage(resources: Resources, result: AnkiSend): String = when (result) {
    is AnkiSend.Sent -> when {
        result.added == 0 && result.skipped == 1 -> resources.getString(R.string.settings_anki_one_already_there)
        result.added == 0 -> resources.getQuantityString(R.plurals.settings_anki_all_already_there, result.skipped, result.skipped)
        result.skipped == 0 -> resources.getQuantityString(R.plurals.settings_anki_added, result.added, result.added)
        else -> resources.getString(
            R.string.settings_anki_added_and_skipped,
            resources.getQuantityString(R.plurals.settings_anki_added, result.added, result.added),
            resources.getQuantityString(R.plurals.settings_anki_skipped, result.skipped, result.skipped)
        )
    }
    AnkiSend.NoAnkiDroid -> resources.getString(R.string.settings_anki_not_installed)
    AnkiSend.NeedsPermission, AnkiSend.Refused -> resources.getString(R.string.settings_anki_no_permission)
    AnkiSend.Failed -> resources.getString(R.string.settings_anki_failed)
}
