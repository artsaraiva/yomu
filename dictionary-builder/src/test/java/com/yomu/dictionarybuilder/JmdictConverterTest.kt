package com.yomu.dictionarybuilder

import com.yomu.core.learning.DictionaryCodec
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.sql.DriverManager

class JmdictConverterTest {
    @get:Rule val folder = TemporaryFolder()

    private val json = """
        {"version": "3.6.2", "dictDate": "2026-12-07",
         "tags": {"v1": "Ichidan verb", "vt": "transitive verb", "uk": "usually written in kana", "sK": "search-only kanji form"},
         "words": [
          {"id": "1358280",
           "kanji": [{"common": true, "text": "食べる", "tags": []}, {"common": false, "text": "喰べる", "tags": ["sK"]}],
           "kana": [{"common": true, "text": "たべる", "tags": [], "appliesToKanji": ["*"]}],
           "sense": [{"partOfSpeech": ["v1", "vt"], "misc": ["uk"], "field": [], "dialect": [], "info": ["note"],
                      "related": [["食う"]], "gloss": [{"lang": "eng", "text": "to eat"}]}]},
          {"id": "1000040", "kanji": [],
           "kana": [{"common": false, "text": "おなじ", "tags": [], "appliesToKanji": ["*"]}],
           "sense": [{"partOfSpeech": [], "misc": [], "field": [], "dialect": [], "info": [], "gloss": [{"lang": "eng", "text": "same"}]}]}
         ]}
    """.trimIndent()

    @Test
    fun `every written form and reading points at its entry`() {
        val db = convert()

        assertEquals(
            listOf("たべる" to 1358280L, "おなじ" to 1000040L, "喰べる" to 1358280L, "食べる" to 1358280L).sortedBy { it.first },
            query(db, "SELECT text, entry FROM form ORDER BY text") { it.getString(1) to it.getLong(2) }
        )
    }

    @Test
    fun `an entry keeps its shown forms, common flag and senses`() {
        val db = convert()

        val row = query(db, "SELECT kanji, kana, common, senses FROM entry WHERE id = 1358280") {
            listOf(it.getString(1), it.getString(2), it.getInt(3).toString(), it.getString(4))
        }.single()

        assertEquals(listOf("食べる"), DictionaryCodec.decodeForms(row[0]))
        assertEquals(listOf("たべる"), DictionaryCodec.decodeForms(row[1]))
        assertEquals("1", row[2])
        val sense = DictionaryCodec.decodeSenses(row[3], emptyMap()).single()
        assertEquals(listOf("to eat"), sense.glosses)
        assertEquals(listOf("v1", "vt"), sense.partsOfSpeech.map { it.code })
        assertEquals(listOf("uk"), sense.labels.map { it.code })
        assertEquals(listOf("note"), sense.notes)
    }

    @Test
    fun `an entry with no common form is not common`() {
        val db = convert()

        assertEquals(listOf(0), query(db, "SELECT common FROM entry WHERE id = 1000040") { it.getInt(1) })
    }

    @Test
    fun `the tag descriptions and the release are kept`() {
        val db = convert()

        assertEquals("Ichidan verb", query(db, "SELECT description FROM tag WHERE code = 'v1'") { it.getString(1) }.single())
        assertEquals("2026-12-07", query(db, "SELECT value FROM meta WHERE key = 'dictDate'") { it.getString(1) }.single())
    }

    @Test
    fun `a zipped release converts like the bare file`() {
        val zip = folder.newFile("jmdict.json.zip")
        java.util.zip.ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(java.util.zip.ZipEntry("jmdict-eng-3.6.2.json"))
            it.write(json.toByteArray())
        }
        val db = File(folder.root, "zipped.db")

        JmdictConverter.convert(zip, db)

        assertEquals(listOf(2), query(db, "SELECT count(*) FROM entry") { it.getInt(1) })
    }

    private fun convert(): File {
        val source = folder.newFile("jmdict.json").apply { writeText(json) }
        return File(folder.root, "jmdict.db").also { JmdictConverter.convert(source, it) }
    }

    private fun <T> query(db: File, sql: String, row: (java.sql.ResultSet) -> T): List<T> =
        DriverManager.getConnection("jdbc:sqlite:${db.path}").use { connection ->
            connection.createStatement().executeQuery(sql).use { rows ->
                buildList { while (rows.next()) add(row(rows)) }
            }
        }
}
