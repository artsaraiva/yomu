package com.yomu.app.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.yomu.app.service.LanguageSwitch
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.YomuTheme
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1200dp-xhdpi")
class LanguageSheetTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val cat = SlotDeliverable("cat", "CAT-Translate 1.4B", 900_000_000L, "MIT", multilingual = false, sourceLanguages = setOf(SourceLanguage.JAPANESE))
    private val qwen = SlotDeliverable("qwen", "Qwen2.5 1.5B Instruct", 1_073_741_824L, "Apache-2.0", multilingual = true, sourceLanguages = SourceLanguage.entries.toSet())

    @Test
    fun `languageLabel formats source arrow target`() {
        assertEquals("Japanese → English", languageLabel(SourceLanguage.JAPANESE, TargetLanguage.ENGLISH))
        assertEquals("Korean → English", languageLabel(SourceLanguage.KOREAN, TargetLanguage.ENGLISH))
        assertEquals("Korean → Brazilian Portuguese", languageLabel(SourceLanguage.KOREAN, TargetLanguage.BRAZILIAN_PORTUGUESE))
    }

    @Test
    fun `sourceLanguageOfferText names the download size or says already on this phone`() {
        val withDownload = LanguageSwitch.SourceOffer(SourceLanguage.KOREAN, cat, qwen, llmDownloadBytes = 1_073_741_824L)
        val alreadyOnPhone = LanguageSwitch.SourceOffer(SourceLanguage.KOREAN, cat, qwen, llmDownloadBytes = 0L)

        assertEquals(
            "CAT-Translate 1.4B can't read Korean. Qwen2.5 1.5B Instruct can read Korean. It downloads 1.0 GB first.",
            sourceLanguageOfferText(withDownload)
        )
        assertEquals(
            "CAT-Translate 1.4B can't read Korean. Qwen2.5 1.5B Instruct can read Korean. It's already on this phone.",
            sourceLanguageOfferText(alreadyOnPhone)
        )
    }

    @Test
    fun `LanguageSheet shows Read from above Translate into and stays open on taps until an offer opens`() {
        var source by mutableStateOf(SourceLanguage.JAPANESE)
        var target by mutableStateOf(TargetLanguage.ENGLISH)
        var offerOpen by mutableStateOf(false)
        var dismissed = false

        compose.setContent {
            YomuTheme(DayPaper) {
                LanguageSheet(
                    source = source,
                    target = target,
                    sourceUnavailable = { null },
                    targetUnavailable = { null },
                    onChooseSource = { source = it },
                    onChooseTarget = { target = it },
                    onDismiss = { dismissed = true },
                    offerOpen = offerOpen
                )
            }
        }

        val readFrom = compose.onNodeWithText("Read from").getUnclippedBoundsInRoot()
        val translateInto = compose.onNodeWithText("Translate into").getUnclippedBoundsInRoot()
        assertTrue(readFrom.bottom <= translateInto.top)

        compose.onNodeWithText("Korean").performClick()
        assertEquals(SourceLanguage.KOREAN, source)
        assertFalse(dismissed)

        compose.onNodeWithText("Spanish").performClick()
        assertEquals(TargetLanguage.SPANISH, target)
        assertFalse(dismissed)

        offerOpen = true
        compose.waitForIdle()
        assertTrue(dismissed)
    }

    @Test
    fun `SourceLanguageOfferDialog renders blocked model, offered model, and Switch or Keep actions`() {
        val offer = LanguageSwitch.SourceOffer(SourceLanguage.KOREAN, cat, qwen, llmDownloadBytes = 0L)
        var accepted = false
        var declined = false

        compose.setContent {
            YomuTheme(DayPaper) {
                SourceLanguageOfferDialog(
                    offer = offer,
                    keep = SourceLanguage.JAPANESE,
                    onAccept = { accepted = true },
                    onDecline = { declined = true }
                )
            }
        }

        compose.onNodeWithText("Switch to Qwen2.5 1.5B Instruct?").assertIsDisplayed()
        compose.onNodeWithText("CAT-Translate 1.4B can't read Korean. Qwen2.5 1.5B Instruct can read Korean. It's already on this phone.").assertIsDisplayed()
        compose.onNodeWithText("Switch").performClick()
        assertTrue(accepted)
        compose.onNodeWithText("Keep Japanese").performClick()
        assertTrue(declined)
    }
}
