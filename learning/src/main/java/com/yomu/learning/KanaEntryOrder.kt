package com.yomu.learning

import com.atilika.kuromoji.ipadic.Token
import com.yomu.core.learning.DictionaryEntry

/**
 * [entries] for a word written in kana, best fit for [token] first: an entry whose part of speech matches the
 * token's comes first, then a common entry, then one usually written in kana (JMdict's `uk`). Many entries
 * share a kana form (`いる` is 射る, 要る, 居る…), so the dictionary's own order says little about which one
 * the text means. Ties keep the dictionary's order.
 */
internal fun kanaEntryOrder(entries: List<DictionaryEntry>, token: Token): List<DictionaryEntry> {
    val partOfSpeech = token.jmdictPartOfSpeech()
    return entries.sortedWith(
        compareByDescending<DictionaryEntry> { entry -> partOfSpeech != null && entry.hasPartOfSpeech(partOfSpeech) }
            .thenByDescending { it.common }
            .thenByDescending { it.isUsuallyKana() }
    )
}

private fun DictionaryEntry.hasPartOfSpeech(code: Regex): Boolean =
    senses.any { sense -> sense.partsOfSpeech.any { code.matches(it.code) } }

private fun DictionaryEntry.isUsuallyKana(): Boolean = senses.any { sense -> sense.labels.any { it.code == "uk" } }

/** The JMdict part-of-speech codes that fit the token's IPADIC part of speech, such as `v1` for an ichidan verb. */
private fun Token.jmdictPartOfSpeech(): Regex? = when (partOfSpeechLevel1) {
    "動詞" -> verbClass(conjugationType)
    "形容詞" -> Regex("adj-i.*")
    "名詞" -> if (partOfSpeechLevel2 == "形容動詞語幹") Regex("adj-na") else Regex("n(-.*)?")
    "副詞" -> Regex("adv.*")
    "連体詞" -> Regex("adj-pn")
    "感動詞" -> Regex("int")
    "接続詞" -> Regex("conj")
    "助詞" -> Regex("prt")
    else -> null
}

private fun verbClass(conjugationType: String?): Regex? = when {
    conjugationType == null -> null
    conjugationType.startsWith("一段") -> Regex("v1.*")
    conjugationType.startsWith("五段") -> Regex("v5.*")
    conjugationType.startsWith("サ変") -> Regex("vs.*")
    conjugationType.startsWith("カ変") -> Regex("vk")
    else -> null
}
