package com.yomu.learning

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BundledDatabaseTest {
    @get:Rule val folder = TemporaryFolder()
    private var opens = 0
    private val asset = { opens++; "database".byteInputStream() }

    @Test
    fun `the asset is copied out on first use`() {
        val file = BundledDatabase(folder.root, "jmdict-2.db", asset).file()

        assertEquals("database", file.readText())
        assertEquals(File(folder.root, "jmdict-2.db"), file)
    }

    @Test
    fun `a copy already there is used as it is`() {
        BundledDatabase(folder.root, "jmdict-2.db", asset).file()

        BundledDatabase(folder.root, "jmdict-2.db", asset).file()

        assertEquals(1, opens)
    }

    @Test
    fun `a copy of an older release is deleted`() {
        File(folder.root, "jmdict-1.db").writeText("old")

        BundledDatabase(folder.root, "jmdict-2.db", asset).file()

        assertEquals(listOf("jmdict-2.db"), folder.root.list().orEmpty().toList())
    }

    @Test
    fun `a copy cut short is made again`() {
        File(folder.root, "jmdict-2.db.part").writeText("data")

        val file = BundledDatabase(folder.root, "jmdict-2.db", asset).file()

        assertEquals("database", file.readText())
        assertEquals(listOf("jmdict-2.db"), folder.root.list().orEmpty().toList())
    }
}
