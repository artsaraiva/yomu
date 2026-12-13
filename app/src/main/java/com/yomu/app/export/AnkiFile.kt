package com.yomu.app.export

import com.yomu.app.db.entities.SavedWordEntity

/**
 * [words] as a tab-separated file that Anki 2.1.54+ and AnkiDroid import with no setup (#717): its headers pick the
 * Basic note type, which every Anki profile has, the Yomu deck and the yomu tag. A custom note type would have to be
 * made by hand before the import, so the word goes on the front and its reading, meanings, sentence and translation on
 * the back. The third column is a stable id, so importing a newer file updates the notes instead of adding them again.
 */
fun ankiFile(words: List<SavedWordEntity>): String = buildString {
    append("#separator:tab\n")
    append("#html:true\n")
    append("#notetype:Basic\n")
    append("#deck:$ANKI_DECK\n")
    append("#tags:$ANKI_TAG\n")
    append("#columns:Front\tBack\tGUID\n")
    append("#guid column:3\n")
    words.forEach { word -> append(ankiHtml(word.dictionaryForm), '\t', back(word), '\t', ankiGuid(word), '\n') }
}

/** The back of [word]'s card: its reading unless the word is already kana, its meanings, then its sentence in context. */
private fun back(word: SavedWordEntity): String {
    val definition = listOfNotNull(ankiHtml(word.reading).takeIf { word.reading != word.dictionaryForm }, ankiMeanings(word.senses))
    val context = listOfNotNull(
        ankiHtml(word.sentence).takeIf { it.isNotEmpty() },
        ankiHtml(word.translation).takeIf { it.isNotEmpty() }?.let { "<i>$it</i>" }
    )
    return (definition + if (context.isEmpty()) emptyList() else listOf("") + context).joinToString("<br>")
}
