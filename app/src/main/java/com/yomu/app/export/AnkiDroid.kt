package com.yomu.app.export

/**
 * The AnkiDroid calls that sending saved words makes (#717), behind an interface so [AnkiSender] is tested with a fake.
 * Anything but [isInstalled] may throw [SecurityException] when AnkiDroid's permission is missing.
 */
interface AnkiDroid {
    /** Whether a version of AnkiDroid that takes notes from other apps is installed. */
    fun isInstalled(): Boolean

    /** Whether Android has granted Yomu AnkiDroid's permission to add notes. */
    fun hasPermission(): Boolean

    /** AnkiDroid's decks, by id. */
    suspend fun decks(): Map<Long, String>

    /** Makes a deck called [name] and returns its id, or null if AnkiDroid couldn't. */
    suspend fun addDeck(name: String): Long?

    /** AnkiDroid's note types, by id. */
    suspend fun noteTypes(): Map<Long, String>

    /** Makes the note type [type], new cards going to deck [deckId], and returns its id, or null if AnkiDroid couldn't. */
    suspend fun addNoteType(type: AnkiNoteType, deckId: Long): Long?

    /** Which of [firstFields] a note of type [noteTypeId] already has as its first field, by AnkiDroid's duplicate check. */
    suspend fun firstFieldsInAnki(noteTypeId: Long, firstFields: List<String>): Set<String>

    /** Adds [notes], each its fields in order, as notes of type [noteTypeId] in deck [deckId] with [tags]; returns how many were added. */
    suspend fun addNotes(noteTypeId: Long, deckId: Long, notes: List<List<String>>, tags: Set<String>): Int
}

/** A note type: its [name], its [fields] in order, and the one card it makes from [front] and [back], styled by [css]. */
data class AnkiNoteType(
    val name: String,
    val fields: List<String>,
    val cardName: String,
    val front: String,
    val back: String,
    val css: String
)

/** The note type Yomu makes in AnkiDroid: the word on the front, its reading, meanings and sentence on the back. */
val YOMU_NOTE_TYPE = AnkiNoteType(
    name = "Yomu",
    fields = listOf("Word", "Reading", "Meanings", "Sentence", "Translation"),
    cardName = "Recognition",
    front = """<div class="word">{{Word}}</div>""",
    back = """{{FrontSide}}<hr id="answer"><div class="reading">{{Reading}}</div><div class="meanings">{{Meanings}}</div>""" +
        """{{#Sentence}}<div class="sentence">{{Sentence}}</div>{{/Sentence}}""" +
        """{{#Translation}}<div class="translation">{{Translation}}</div>{{/Translation}}""",
    css = ".card { font-family: sans-serif; font-size: 20px; text-align: center; }\n" +
        ".word { font-size: 40px; }\n" +
        ".reading { font-size: 24px; margin-bottom: 12px; }\n" +
        ".meanings { display: inline-block; text-align: left; }\n" +
        ".sentence { margin-top: 20px; }\n" +
        ".translation { font-style: italic; opacity: 0.7; }\n"
)
