package com.yomu.app.service

import android.content.Intent
import com.yomu.app.MainActivity
import com.yomu.app.translation.AppDestination
import com.yomu.core.Constants
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OverlaySourceSwitchTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `openAppIntent puts source language extra for source offer deep-link`() {
        val intent = openAppIntent(context, sourceLanguage = SourceLanguage.KOREAN)

        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(SourceLanguage.KOREAN.code, intent.getStringExtra(Constants.PREF_SOURCE_LANGUAGE))
        assertNull(intent.getStringExtra(MainActivity.EXTRA_TARGET_LANGUAGE))
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
    }

    @Test
    fun `openAppIntent preserves target language and destination route extras`() {
        val intent = openAppIntent(context, language = TargetLanguage.SPANISH, destination = AppDestination("settings"))

        assertEquals(TargetLanguage.SPANISH.code, intent.getStringExtra(MainActivity.EXTRA_TARGET_LANGUAGE))
        assertEquals("settings", intent.getStringExtra(MainActivity.EXTRA_ROUTE))
        assertNull(intent.getStringExtra(Constants.PREF_SOURCE_LANGUAGE))
    }

    @Test
    fun `choosing a compatible source saves it, clears drawn page, and updates switch`() = runTest {
        val events = mutableListOf<String>()

        applySourceChoice(
            source = SourceLanguage.KOREAN,
            switchSource = { LanguageSwitch.Done },
            saveSource = { events += "save:${it.code}" },
            clearDrawnPage = { events += "clear" },
            updateSwitch = { events += "update" },
            openOffer = { events += "offer:${it.code}" }
        )

        assertEquals(listOf("save:ko", "clear", "update"), events)
    }

    @Test
    fun `choosing a source requiring a model switch opens the offer without saving or clearing`() = runTest {
        val events = mutableListOf<String>()
        val cat = SlotDeliverable("cat", "CAT", 1L, "Apache-2.0", multilingual = false, sourceLanguages = setOf(SourceLanguage.JAPANESE))
        val qwen = SlotDeliverable("qwen", "Qwen", 2L, "Apache-2.0", multilingual = true, sourceLanguages = SourceLanguage.entries.toSet())

        applySourceChoice(
            source = SourceLanguage.KOREAN,
            switchSource = { LanguageSwitch.SourceOffer(it, cat, qwen, qwen.sizeBytes) },
            saveSource = { events += "save:${it.code}" },
            clearDrawnPage = { events += "clear" },
            updateSwitch = { events += "update" },
            openOffer = { events += "offer:${it.code}" }
        )

        assertEquals(listOf("offer:ko"), events)
    }
}
