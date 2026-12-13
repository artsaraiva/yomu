package com.yomu.app.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Sharing an export file, and AnkiDroid's adapter on a phone without AnkiDroid (#717). */
@RunWith(RobolectricTestRunner::class)
class ExportShareTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `the share sheet sends the written file, readable by the app that takes it`() {
        val chooser = context.exportShareIntent("words.txt", "text/plain", "本\tbook\n".encodeToByteArray(), "Anki file")

        val send = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
        assertEquals("text/plain", send?.type)
        assertTrue((send?.flags ?: 0) and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = send?.let { IntentCompat.getParcelableExtra(it, Intent.EXTRA_STREAM, Uri::class.java) }
        assertEquals("${context.packageName}.reports", uri?.authority)
        assertEquals("本\tbook\n", File(context.cacheDir, "exports/words.txt").readText())
    }

    @Test
    fun `a new export clears the earlier one`() {
        val dir = File(context.cacheDir, "exports-test")
        File(dir.apply { mkdirs() }, "old.txt").writeText("old")

        val next = nextExportFile(dir, "new.txt")

        assertEquals(File(dir, "new.txt"), next)
        assertFalse(File(dir, "old.txt").exists())
    }

    @Test
    fun `without AnkiDroid the adapter finds no AnkiDroid and no permission`() {
        val anki = AnkiDroidContentApi(context)

        assertFalse(anki.isInstalled())
        assertFalse(anki.hasPermission())
    }
}
