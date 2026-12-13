package com.yomu.app.db

import androidx.room.TypeConverter
import com.yomu.core.learning.DictionaryTag
import com.yomu.core.learning.Sense
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stores a saved word's senses as one JSON column (#716). JSON rather than more tables: the senses are only ever read
 * whole, with their word, and the exports want every field, tag codes included.
 */
class SensesConverter {
    /** [senses] as the JSON text [toSenses] reads back. */
    @TypeConverter
    fun fromSenses(senses: List<Sense>): String = JSONArray(senses.map { sense ->
        JSONObject()
            .put(GLOSSES, JSONArray(sense.glosses))
            .put(PARTS_OF_SPEECH, tags(sense.partsOfSpeech))
            .put(LABELS, tags(sense.labels))
            .put(NOTES, JSONArray(sense.notes))
    }).toString()

    /** The senses [fromSenses] stored in [json]. */
    @TypeConverter
    fun toSenses(json: String): List<Sense> {
        val array = JSONArray(json)
        return (0 until array.length()).map { index ->
            val sense = array.getJSONObject(index)
            Sense(
                strings(sense.getJSONArray(GLOSSES)),
                tags(sense.getJSONArray(PARTS_OF_SPEECH)),
                tags(sense.getJSONArray(LABELS)),
                strings(sense.getJSONArray(NOTES))
            )
        }
    }

    private fun tags(tags: List<DictionaryTag>) = JSONArray(tags.map { JSONObject().put(CODE, it.code).put(DESCRIPTION, it.description) })

    private fun tags(array: JSONArray): List<DictionaryTag> = (0 until array.length()).map { index ->
        array.getJSONObject(index).let { DictionaryTag(it.getString(CODE), it.getString(DESCRIPTION)) }
    }

    private fun strings(array: JSONArray): List<String> = (0 until array.length()).map(array::getString)

    private companion object {
        const val GLOSSES = "glosses"
        const val PARTS_OF_SPEECH = "partsOfSpeech"
        const val LABELS = "labels"
        const val NOTES = "notes"
        const val CODE = "code"
        const val DESCRIPTION = "description"
    }
}
