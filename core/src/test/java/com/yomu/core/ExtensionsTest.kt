package com.yomu.core

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ExtensionsTest {

    @Test
    fun toFileSizeString_returns_bytes() {
        assertEquals("500 B", 500L.toFileSizeString())
    }

    @Test
    fun toFileSizeString_returns_0b() {
        assertEquals("0 B", 0L.toFileSizeString())
    }

    @Test
    fun toFileSizeString_shows_kilobytes_without_decimals() {
        assertEquals("1 KB", 1024L.toFileSizeString())
        assertEquals("2 KB", 1800L.toFileSizeString())
    }

    @Test
    fun toFileSizeString_shows_megabytes_without_decimals() {
        assertEquals("1 MB", MB.toFileSizeString())
        assertEquals("900 MB", (900 * MB).toFileSizeString())
        assertEquals("66 MB", (65 * MB + 600 * KB).toFileSizeString())
    }

    @Test
    fun toFileSizeString_shows_gigabytes_to_one_decimal() {
        assertEquals("1.0 GB", GB.toFileSizeString())
        assertEquals("2.0 GB", (2 * GB).toFileSizeString())
        assertEquals("1.5 GB", (GB + GB / 2).toFileSizeString())
        assertEquals("1.0 GB", (GB + 20 * MB).toFileSizeString())
        assertEquals("4.7 GB", (4 * GB + 700 * MB).toFileSizeString())
    }

    @Test
    fun toFileSizeString_moves_up_a_unit_when_rounding_reaches_it() {
        assertEquals("1.0 GB", (GB - 1).toFileSizeString())
        assertEquals("1 MB", (MB - 1).toFileSizeString())
        assertEquals("1023 MB", (1023 * MB).toFileSizeString())
    }

    @Test
    fun handleErrors_catches_exception() = runTest {
        var caught: Throwable? = null
        val e = RuntimeException("test")
        val flow = flow<Int> { throw e }.handleErrors { caught = it }
        flow.collect {}
        assertEquals(e, caught)
    }

    @Test
    fun handleErrors_passes_through_values() = runTest {
        val values = mutableListOf<Int>()
        val flow = flowOf(1, 2, 3).handleErrors { }
        flow.collect { values.add(it) }
        assertEquals(listOf(1, 2, 3), values)
    }

    private companion object {
        const val KB = 1024L
        const val MB = 1024 * KB
        const val GB = 1024 * MB
    }
}
