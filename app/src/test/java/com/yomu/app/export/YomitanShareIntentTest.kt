package com.yomu.app.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.export.YomitanDictionaryTest.Companion.word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneOffset
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
class YomitanShareIntentTest {

    @Test
    fun `the share sheet offers the zip from the exports folder with a read grant`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val chooser = context.yomitanShareIntent(listOf(word()), ZonedDateTime.of(2026, 12, 13, 14, 5, 30, 0, ZoneOffset.UTC))

        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: error("no send intent")
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: error("no stream")
        assertEquals("application/zip", send.type)
        assertEquals("${context.packageName}.reports", uri.authority)
        assertEquals("/exports/yomu-saved-words-yomitan-20261213-140530.zip", uri.path)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(uri, send.clipData?.getItemAt(0)?.uri)
    }
}
