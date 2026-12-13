package com.yomu.app.export

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.yomu.app.db.entities.SavedWordEntity

/**
 * [word] as one entry of a Yomitan term bank (format 3): term, reading (empty when the word is its own reading),
 * definition tags, deinflection rules, score, glossary, sequence and term tags. The glossary is structured content:
 * the senses as a list, then the sentence the word was saved from, then its translation.
 */
internal fun yomitanTerm(word: SavedWordEntity): JsonArray {
    val codes = word.senses.flatMap { sense -> sense.partsOfSpeech.map { it.code } }.distinct()
    return JsonArray().apply {
        add(word.dictionaryForm)
        add(if (word.reading == word.dictionaryForm) "" else word.reading)
        add(codes.joinToString(" "))
        add(codes.mapNotNull { deinflectionRule(it, word.dictionaryForm) }.distinct().joinToString(" "))
        add(0)
        add(JsonArray().apply { add(glossary(word)) })
        add(word.entryId)
        add("")
    }
}

/**
 * The Yomitan rule a JMdict part-of-speech [code] stands for, or null when it has none. A rule tells Yomitan the word
 * inflects that way, so it is given only when [form] ends as such a word does: JMdict marks a noun that takes suru `vs`,
 * yet the saved noun has no suru to inflect.
 */
private fun deinflectionRule(code: String, form: String): String? = when {
    code.startsWith("v5") -> "v5"
    code == "v1" || code == "v1-s" -> "v1".takeIf { form.endsWith("る") }
    code == "vk" -> "vk".takeIf { form.endsWith("る") }
    code == "vs" || code == "vs-i" || code == "vs-s" -> "vs".takeIf { form.endsWith("する") }
    code == "adj-i" -> "adj-i".takeIf { form.endsWith("い") }
    else -> null
}

private fun glossary(word: SavedWordEntity) = JsonObject().apply {
    addProperty("type", "structured-content")
    add("content", JsonArray().apply {
        add(element("ol", JsonArray().apply {
            word.senses.forEach { add(element("li", JsonPrimitive(it.glosses.joinToString("; ")))) }
        }))
        if (word.sentence.isNotBlank()) add(element("div", lines(word.sentence)).apply { addProperty("lang", word.sourceLanguage) })
        if (word.translation.isNotBlank()) add(element("div", lines(word.translation)))
    })
}

private fun element(tag: String, content: JsonElement) = JsonObject().apply {
    addProperty("tag", tag)
    add("content", content)
}

/** [text] as one text node, or its lines with a `br` between them, since Yomitan may fold a bare line break. */
private fun lines(text: String): JsonElement {
    val lines = text.lines()
    if (lines.size == 1) return JsonPrimitive(text)
    return JsonArray().apply {
        lines.forEachIndexed { index, line ->
            if (index > 0) add(JsonObject().apply { addProperty("tag", "br") })
            add(line)
        }
    }
}
