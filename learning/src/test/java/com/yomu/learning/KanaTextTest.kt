package com.yomu.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KanaTextTest {
    @Test
    fun `katakana becomes hiragana and the rest stays`() {
        assertEquals("きょう", "キョウ".toHiragana())
        assertEquals("けーきゔ一ヶ月", "ケーキヴ一ヶ月".toHiragana())
        assertEquals("abc、", "abc、".toHiragana())
    }

    @Test
    fun `kanji is found, iteration mark included`() {
        assertTrue("食べる".hasKanji())
        assertTrue("々".hasKanji())
        assertFalse("たべるケーキ、abc".hasKanji())
    }
}
