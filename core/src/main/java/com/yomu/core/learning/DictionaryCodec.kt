package com.yomu.core.learning

/**
 * How the bundled dictionary database stores an entry's forms and senses in one text column each, shared by
 * the build step that writes it and the app that reads it. A column per field in tables of their own would
 * add megabytes of row overhead for nothing a lookup needs.
 *
 * JMdict text never holds ASCII control characters, so the separators are the information separators:
 * unit (items in a list), record (fields of a sense) and group (senses of an entry).
 */
object DictionaryCodec {
    private const val ITEM = '\u001F'
    private const val FIELD = '\u001E'
    private const val SENSE = '\u001D'

    /** [forms] as one column value. */
    fun encodeForms(forms: List<String>): String = forms.joinToString(ITEM.toString())

    /** The forms [encodeForms] stored in [value]. */
    fun decodeForms(value: String): List<String> = items(value)

    /** [senses] as one column value, keeping only each tag's code; the descriptions live in their own table. */
    fun encodeSenses(senses: List<Sense>): String = senses.joinToString(SENSE.toString()) { sense ->
        listOf(
            sense.partsOfSpeech.joinToString(ITEM.toString()) { it.code },
            sense.labels.joinToString(ITEM.toString()) { it.code },
            sense.notes.joinToString(ITEM.toString()),
            sense.glosses.joinToString(ITEM.toString())
        ).joinToString(FIELD.toString())
    }

    /**
     * The senses [encodeSenses] stored in [value], each tag described from [tags] (code to description), or
     * by its code when the table lacks it.
     */
    fun decodeSenses(value: String, tags: Map<String, String>): List<Sense> =
        value.split(SENSE).filter { it.isNotEmpty() }.map { sense ->
            val (partsOfSpeech, labels, notes, glosses) = sense.split(FIELD)
            fun described(field: String) = items(field).map { DictionaryTag(it, tags[it] ?: it) }
            Sense(items(glosses), described(partsOfSpeech), described(labels), items(notes))
        }

    private fun items(value: String): List<String> = if (value.isEmpty()) emptyList() else value.split(ITEM)
}
