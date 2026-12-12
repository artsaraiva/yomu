package com.yomu.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingDirectionPreferenceTest {

    @Test
    fun `a stored code names its reading direction preference`() {
        assertEquals(ReadingDirectionPreference.AUTO, ReadingDirectionPreference.fromCode("auto"))
        assertEquals(ReadingDirectionPreference.RIGHT_TO_LEFT, ReadingDirectionPreference.fromCode("rtl"))
        assertEquals(ReadingDirectionPreference.LEFT_TO_RIGHT, ReadingDirectionPreference.fromCode("ltr"))
    }

    @Test
    fun `an unknown or missing code defaults to Auto`() {
        assertEquals(ReadingDirectionPreference.AUTO, ReadingDirectionPreference.fromCode(null))
        assertEquals(ReadingDirectionPreference.AUTO, ReadingDirectionPreference.fromCode(""))
        assertEquals(ReadingDirectionPreference.AUTO, ReadingDirectionPreference.fromCode("vertical"))
    }

    @Test
    fun `Auto resolves to each source language's default reading direction`() {
        assertEquals(ReadingDirection.RIGHT_TO_LEFT, ReadingDirectionPreference.AUTO.resolve(SourceLanguage.JAPANESE))
        assertEquals(ReadingDirection.LEFT_TO_RIGHT, ReadingDirectionPreference.AUTO.resolve(SourceLanguage.KOREAN))
        assertEquals(ReadingDirection.LEFT_TO_RIGHT, ReadingDirectionPreference.AUTO.resolve(SourceLanguage.CHINESE))
    }

    @Test
    fun `explicit preferences override every source language's default`() {
        for (source in SourceLanguage.entries) {
            assertEquals(ReadingDirection.RIGHT_TO_LEFT, ReadingDirectionPreference.RIGHT_TO_LEFT.resolve(source))
            assertEquals(ReadingDirection.LEFT_TO_RIGHT, ReadingDirectionPreference.LEFT_TO_RIGHT.resolve(source))
        }
    }

    @Test
    fun `each preference carries its reader-facing label`() {
        assertEquals("Auto (by language)", ReadingDirectionPreference.AUTO.label)
        assertEquals("Right to left", ReadingDirectionPreference.RIGHT_TO_LEFT.label)
        assertEquals("Left to right", ReadingDirectionPreference.LEFT_TO_RIGHT.label)
    }
}
