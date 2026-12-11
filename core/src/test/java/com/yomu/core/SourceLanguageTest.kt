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
}
