package com.yomu.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceLanguageTest {

    @Test
    fun `a stored code names its source language`() {
        assertEquals(SourceLanguage.JAPANESE, SourceLanguage.fromCode("ja"))
        assertEquals(SourceLanguage.KOREAN, SourceLanguage.fromCode("ko"))
    }

    @Test
    fun `an unknown or missing code defaults to Japanese`() {
        assertEquals(SourceLanguage.JAPANESE, SourceLanguage.fromCode(null))
        assertEquals(SourceLanguage.JAPANESE, SourceLanguage.fromCode(""))
        assertEquals(SourceLanguage.JAPANESE, SourceLanguage.fromCode("zh"))
        assertEquals(SourceLanguage.JAPANESE, SourceLanguage.fromCode("unknown"))
    }

    @Test
    fun `each source language carries its prompt name and default reading direction`() {
        assertEquals("Japanese", SourceLanguage.JAPANESE.promptName)
        assertEquals(ReadingDirection.RIGHT_TO_LEFT, SourceLanguage.JAPANESE.defaultReadingDirection)
        assertEquals("Korean", SourceLanguage.KOREAN.promptName)
        assertEquals(ReadingDirection.LEFT_TO_RIGHT, SourceLanguage.KOREAN.defaultReadingDirection)
    }

    @Test
    fun `TranslatablePage defaults source language to Japanese and keeps an explicit one`() {
        val defaultPage = TranslatablePage(emptyList())
        val koreanPage = TranslatablePage(emptyList(), TargetLanguage.ENGLISH, SourceLanguage.KOREAN)

        assertEquals(SourceLanguage.JAPANESE, defaultPage.sourceLanguage)
        assertEquals(SourceLanguage.KOREAN, koreanPage.sourceLanguage)
    }

    @Test
    fun `ModelProfile renders system message placeholders for source and target languages`() {
        val template = "You are a manga translator. You translate ${ModelProfile.SOURCE_PLACEHOLDER} into natural ${ModelProfile.TARGET_PLACEHOLDER}."
        val profile = ModelProfile("/m.gguf", idKeyedBatch = true, TranslationPromptMode.TRANSLATION_ONLY, systemMessage = template)

        assertEquals(
            "You are a manga translator. You translate Japanese into natural English.",
            profile.systemMessageFor(SourceLanguage.JAPANESE, TargetLanguage.ENGLISH)
        )
        assertEquals(
            "You are a manga translator. You translate Korean into natural English.",
            profile.systemMessageFor(SourceLanguage.KOREAN, TargetLanguage.ENGLISH)
        )
        assertEquals(
            "You are a manga translator. You translate Korean into natural Brazilian Portuguese.",
            profile.systemMessageFor(SourceLanguage.KOREAN, TargetLanguage.BRAZILIAN_PORTUGUESE)
        )
    }

    @Test
    fun `ModelProfile keeps empty or literal system messages unchanged`() {
        val empty = ModelProfile("/m.gguf", idKeyedBatch = true, TranslationPromptMode.TRANSLATION_ONLY)
        val literal = empty.copy(systemMessage = "You are a manga translator.")

        assertEquals("", empty.systemMessageFor(SourceLanguage.KOREAN, TargetLanguage.SPANISH))
        assertEquals("You are a manga translator.", literal.systemMessageFor(SourceLanguage.KOREAN, TargetLanguage.SPANISH))
    }
}
