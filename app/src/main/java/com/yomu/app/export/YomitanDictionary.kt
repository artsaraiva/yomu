package com.yomu.app.export

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.yomu.app.db.entities.SavedWordEntity
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** The title before the export time. Yomitan refuses a second dictionary with a title it already has, hence the time. */
internal const val YOMITAN_TITLE = "Yomu saved words"

private const val INDEX_FILE = "index.json"
private const val TERM_BANK_FILE = "term_bank_1.json"
private const val FORMAT = 3
private val TITLE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private const val ATTRIBUTION = "Meanings from the JMdict dictionary file, the property of the Electronic Dictionary " +
    "Research and Development Group (EDRDG), used under the Group's licence (CC BY-SA 4.0)."
private const val DESCRIPTION = "Words saved in Yomu while reading, with the sentence each was met in and its translation."

private val gson = GsonBuilder().disableHtmlEscaping().create()

/**
 * The saved [words] as a Yomitan dictionary (#718, ADR-0028): its files by name, `index.json` then `term_bank_1.json`,
 * as UTF-8 JSON, ready to zip. [exportedAt] names the dictionary and is its revision, so each export imports as a new
 * dictionary beside the earlier ones.
 */
fun yomitanDictionaryFiles(words: List<SavedWordEntity>, exportedAt: ZonedDateTime): List<Pair<String, ByteArray>> = listOf(
    INDEX_FILE to json(index(exportedAt)),
    TERM_BANK_FILE to json(JsonArray().apply { words.forEach { add(yomitanTerm(it)) } })
)

private fun index(exportedAt: ZonedDateTime) = JsonObject().apply {
    addProperty("title", "$YOMITAN_TITLE ${exportedAt.format(TITLE_TIME)}")
    addProperty("revision", exportedAt.toInstant().truncatedTo(ChronoUnit.SECONDS).toString())
    addProperty("format", FORMAT)
    addProperty("sequenced", false)
    addProperty("author", "Yomu")
    addProperty("description", DESCRIPTION)
    addProperty("attribution", ATTRIBUTION)
    // JMdict's meanings are English whatever the reader's target language.
    addProperty("sourceLanguage", "ja")
    addProperty("targetLanguage", "en")
}

private fun json(element: JsonElement): ByteArray = gson.toJson(element).toByteArray(Charsets.UTF_8)
