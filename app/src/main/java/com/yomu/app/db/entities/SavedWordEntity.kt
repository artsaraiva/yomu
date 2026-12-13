package com.yomu.app.db.entities

import androidx.room.Entity
import com.yomu.core.learning.Sense

/**
 * A word the reader saved from a bubble's word view (#716, ADR-0028), keyed by its [dictionaryForm] and [reading], so
 * saving the same word again replaces it.
 *
 * [reading] is the entry's kana reading, the same as [dictionaryForm] for a word written in kana. [senses] are the
 * meanings the word view showed, with their parts of speech and labels as JMdict codes and descriptions, and [entryId]
 * is the JMdict entry they came from. [sentence] is the bubble's original text as the card showed it, fixed if the
 * reader fixed it, and [translation] the bubble's translation. [sourceLanguage] is a `SourceLanguage.code`.
 */
@Entity(tableName = "saved_words", primaryKeys = ["dictionaryForm", "reading"])
data class SavedWordEntity(
    val dictionaryForm: String,
    val reading: String,
    val senses: List<Sense>,
    val entryId: Long,
    val sentence: String,
    val translation: String,
    val sourceLanguage: String,
    val savedAt: Long = System.currentTimeMillis()
)
