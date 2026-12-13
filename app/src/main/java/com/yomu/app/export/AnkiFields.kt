package com.yomu.app.export

import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.core.learning.Sense

/** The deck Yomu's notes go to, in AnkiDroid and in the Anki file. */
const val ANKI_DECK = "Yomu"

/** The tag on every note Yomu makes, so the reader can find them all in Anki. */
const val ANKI_TAG = "yomu"

/**
 * [text] as Anki HTML that shows it as written: `&`, `<`, `>` and `"` become entities, a line break becomes `<br>` and a
 * tab `&#9;`. The result holds no tab, newline or double quote, so it never splits or quotes a field of a
 * tab-separated row.
 */
fun ankiHtml(text: String): String = buildString {
    var index = 0
    while (index < text.length) {
        when (val char = text[index]) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\t' -> append("&#9;")
            '\r' -> {
                append("<br>")
                if (text.getOrNull(index + 1) == '\n') index++
            }
            '\n' -> append("<br>")
            else -> append(char)
        }
        index++
    }
}

/**
 * [senses] as Anki HTML, one line per sense with its glosses joined by "; ", numbered when there's more than one, so the
 * meanings read as the word panel showed them.
 */
fun ankiMeanings(senses: List<Sense>): String {
    val lines = senses.map { ankiHtml(it.glosses.joinToString("; ")) }
    return if (lines.size == 1) lines.single() else lines.mapIndexed { index, line -> "${index + 1}. $line" }.joinToString("<br>")
}

/** A stable id for [word]'s note: one JMdict entry is one saved word, so importing again updates the note. */
internal fun ankiGuid(word: SavedWordEntity): String = "yomu-jmdict-${word.entryId}"
