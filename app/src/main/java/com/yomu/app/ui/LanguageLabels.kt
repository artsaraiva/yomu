package com.yomu.app.ui

import androidx.annotation.StringRes
import com.yomu.app.R
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage

/** The name the reader sees for this language; [SourceLanguage.promptName] stays the English name the prompt needs. */
@get:StringRes
val SourceLanguage.label: Int
    get() = when (this) {
        SourceLanguage.JAPANESE -> R.string.language_japanese
        SourceLanguage.KOREAN -> R.string.language_korean
        SourceLanguage.CHINESE -> R.string.language_chinese
    }

/** The name the reader sees for this language; [TargetLanguage.promptName] stays the English name the prompt needs. */
@get:StringRes
val TargetLanguage.label: Int
    get() = when (this) {
        TargetLanguage.ENGLISH -> R.string.language_english
        TargetLanguage.BRAZILIAN_PORTUGUESE -> R.string.language_brazilian_portuguese
        TargetLanguage.SPANISH -> R.string.language_spanish
        TargetLanguage.FRENCH -> R.string.language_french
        TargetLanguage.GERMAN -> R.string.language_german
        TargetLanguage.RUSSIAN -> R.string.language_russian
    }
