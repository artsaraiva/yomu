package com.yomu.learning

private const val KATAKANA_FIRST = 'ァ'
private const val KATAKANA_LAST = 'ヴ'
private const val KATAKANA_TO_HIRAGANA = 'ァ' - 'ぁ'

/** This text with its katakana written in hiragana; `ー`, `ヶ` (read か or が) and the rest stay as they are. */
internal fun String.toHiragana(): String =
    map { if (it in KATAKANA_FIRST..KATAKANA_LAST) it - KATAKANA_TO_HIRAGANA else it }.joinToString("")

/** Whether this text has a kanji in it, `々` included, so that it has a reading to show. */
internal fun String.hasKanji(): Boolean =
    codePoints().anyMatch { Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN }
