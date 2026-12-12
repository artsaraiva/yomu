package com.yomu.dictionarybuilder

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.yomu.core.learning.DictionaryCodec
import com.yomu.core.learning.DictionaryTag
import com.yomu.core.learning.Sense
import java.io.File
import java.io.InputStream
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.util.zip.ZipInputStream

/**
 * Writes a jmdict-simplified JSON release into the SQLite database the app looks words up in.
 *
 * Tables: `entry` (one row per JMdict entry, forms and senses packed by [DictionaryCodec]), `form` (every
 * written form and reading, search-only spellings too, pointing at its entry; its primary key is the lookup
 * index), `tag` (tag code to description) and `meta` (the release it came from). Examples, cross-references
 * and gloss types are left out to keep the file small.
 */
object JmdictConverter {
    private val SEARCH_ONLY = setOf("sK", "sk")

    /** Converts [source], a release `.json` or its `.zip`, into a new database at [database], replacing any file there. */
    fun convert(source: File, database: File) {
        database.delete()
        DriverManager.getConnection("jdbc:sqlite:${database.path}").use { connection ->
            connection.createStatement().use { statement ->
                SCHEMA.forEach(statement::execute)
            }
            connection.autoCommit = false
            open(source).use { JsonReader(it.reader()).use { reader -> write(reader, connection) } }
            connection.commit()
            connection.autoCommit = true
            connection.createStatement().use { it.execute("VACUUM") }
        }
    }

    private fun open(source: File): InputStream {
        if (!source.name.endsWith(".zip")) return source.inputStream().buffered()
        val zip = ZipInputStream(source.inputStream().buffered())
        while (true) {
            val entry = checkNotNull(zip.nextEntry) { "No .json file in ${source.name}" }
            if (entry.name.endsWith(".json")) return zip
        }
    }

    private fun write(reader: JsonReader, connection: Connection) {
        connection.prepareStatement("INSERT INTO entry (id, common, kanji, kana, senses) VALUES (?, ?, ?, ?, ?)").use { entries ->
            connection.prepareStatement("INSERT OR IGNORE INTO form (text, entry) VALUES (?, ?)").use { forms ->
                connection.prepareStatement("INSERT INTO meta (key, value) VALUES (?, ?)").use { meta ->
                    writeRelease(reader, connection, entries, forms, meta)
                }
            }
        }
    }

    private fun writeRelease(reader: JsonReader, connection: Connection, entries: PreparedStatement, forms: PreparedStatement, meta: PreparedStatement) {
        reader.beginObject()
        while (reader.hasNext()) {
            when (val name = reader.nextName()) {
                "tags" -> writeTags(JsonParser.parseReader(reader).asJsonObject, connection)
                "words" -> {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        writeEntry(JsonParser.parseReader(reader).asJsonObject, entries, forms)
                    }
                    reader.endArray()
                }
                "version", "dictDate" -> meta.run { setString(1, name); setString(2, reader.nextString()); executeUpdate() }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        entries.executeBatch()
        forms.executeBatch()
    }

    private fun writeTags(tags: JsonObject, connection: Connection) {
        connection.prepareStatement("INSERT INTO tag (code, description) VALUES (?, ?)").use { insert ->
            tags.entrySet().forEach { (code, description) ->
                insert.setString(1, code)
                insert.setString(2, description.asString)
                insert.addBatch()
            }
            insert.executeBatch()
        }
    }

    private fun writeEntry(word: JsonObject, entries: PreparedStatement, forms: PreparedStatement) {
        val id = word["id"].asString.toLong()
        val kanji = word.getAsJsonArray("kanji").map { it.asJsonObject }
        val kana = word.getAsJsonArray("kana").map { it.asJsonObject }
        (kanji + kana).forEach { form ->
            forms.setString(1, form["text"].asString)
            forms.setLong(2, id)
            forms.addBatch()
        }
        entries.setLong(1, id)
        entries.setInt(2, if ((kanji + kana).any { it["common"].asBoolean }) 1 else 0)
        entries.setString(3, DictionaryCodec.encodeForms(shown(kanji)))
        entries.setString(4, DictionaryCodec.encodeForms(shown(kana)))
        entries.setString(5, DictionaryCodec.encodeSenses(word.getAsJsonArray("sense").map { sense(it.asJsonObject) }))
        entries.addBatch()
        if (id % BATCH == 0L) {
            entries.executeBatch()
            forms.executeBatch()
        }
    }

    private fun shown(forms: List<JsonObject>): List<String> =
        forms.filter { form -> form.getAsJsonArray("tags").none { it.asString in SEARCH_ONLY } }.map { it["text"].asString }

    private fun sense(sense: JsonObject): Sense = Sense(
        glosses = sense.getAsJsonArray("gloss").map { it.asJsonObject["text"].asString },
        partsOfSpeech = tags(sense.getAsJsonArray("partOfSpeech")),
        labels = listOf("misc", "field", "dialect").flatMap { tags(sense.getAsJsonArray(it)) },
        notes = strings(sense.getAsJsonArray("info"))
    )

    private fun tags(codes: JsonArray?): List<DictionaryTag> = strings(codes).map { DictionaryTag(it, "") }

    private fun strings(values: JsonArray?): List<String> = values?.map { it.asString }.orEmpty()

    private const val BATCH = 1000L

    private val SCHEMA = listOf(
        "PRAGMA journal_mode = OFF",
        "PRAGMA synchronous = OFF",
        "CREATE TABLE entry (id INTEGER PRIMARY KEY, common INTEGER NOT NULL, kanji TEXT NOT NULL, kana TEXT NOT NULL, senses TEXT NOT NULL)",
        "CREATE TABLE form (text TEXT NOT NULL, entry INTEGER NOT NULL, PRIMARY KEY (text, entry)) WITHOUT ROWID",
        "CREATE TABLE tag (code TEXT PRIMARY KEY, description TEXT NOT NULL) WITHOUT ROWID",
        "CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID"
    )
}
