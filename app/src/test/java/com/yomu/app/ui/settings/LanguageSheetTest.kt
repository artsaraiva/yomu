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
import com.yomu.app.ui.home.DATA_LIMIT_WARNING
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.YomuTheme
import com.yomu.core.Constants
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
    private val resources get() = compose.activity.resources

    private val cat = SlotDeliverable("cat", "CAT-Translate 1.4B", 900_000_000L, "MIT", multilingual = false, sourceLanguages = setOf(SourceLanguage.JAPANESE))
    private val qwen = SlotDeliverable("qwen", "Qwen2.5 1.5B Instruct", 1_073_741_824L, "Apache-2.0", multilingual = true, sourceLanguages = SourceLanguage.entries.toSet())

    @Test
    @Config(qualifiers = "w412dp-h900dp-xhdpi")
    fun `all targets are visible on opening when the full list fits`() {
        compose.setContent {
            YomuTheme {
                LanguageSheet(
                    SourceLanguage.JAPANESE, TargetLanguage.RUSSIAN,
                    sourceUnavailable = { null }, targetUnavailable = { null },
                    onChooseSource = {}, onChooseTarget = {}, onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("Japanese").assertIsDisplayed()
        compose.onNodeWithText("Russian").assertIsDisplayed()
    }

    @Test
    fun `languageLabel formats source arrow target`() {
        assertEquals("Japanese → English", languageLabel(resources, SourceLanguage.JAPANESE, TargetLanguage.ENGLISH))
        assertEquals("Korean → English", languageLabel(resources, SourceLanguage.KOREAN, TargetLanguage.ENGLISH))
        assertEquals("Korean → Brazilian Portuguese", languageLabel(resources, SourceLanguage.KOREAN, TargetLanguage.BRAZILIAN_PORTUGUESE))
    }

    @Test
    fun `sourceLanguageOfferText names the download size or says already on this phone`() {
        val withDownload = LanguageSwitch.SourceOffer(SourceLanguage.KOREAN, cat, qwen, llmDownloadBytes = 1_073_741_824L)
        val alreadyOnPhone = LanguageSwitch.SourceOffer(SourceLanguage.KOREAN, cat, qwen, llmDownloadBytes = 0L)

        assertEquals(
            "CAT-Translate 1.4B can't read Korean. Qwen2.5 1.5B Instruct can read Korean. It downloads 1.0 GB first.",
            sourceLanguageOfferText(resources, withDownload)
        )
        assertEquals(
            "CAT-Translate 1.4B can't read Korean. Qwen2.5 1.5B Instruct can read Korean. It's already on this phone.",
            sourceLanguageOfferText(resources, alreadyOnPhone)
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

    @Test
    fun `SourceLanguageOfferDialog renders OCR-only Chinese offer with 22 MB download and Download action`() {
        val offer = LanguageSwitch.SourceOffer(
            language = SourceLanguage.CHINESE,
            ocrModelId = Constants.PP_OCRV6_ZH_MODEL_ID,
            ocrDownloadBytes = 23_014_915L
        )
        var accepted = false

        compose.setContent {
            YomuTheme(DayPaper) {
                SourceLanguageOfferDialog(
                    offer = offer,
                    keep = SourceLanguage.JAPANESE,
                    onAccept = { accepted = true },
                    onDecline = {}
                )
            }
        }

        compose.onNodeWithText("Download Chinese text reader?").assertIsDisplayed()
        compose.onNodeWithText("Reading Chinese needs the Chinese text reader. It downloads 22 MB first.").assertIsDisplayed()
        compose.onNodeWithText(resources.getString(DATA_LIMIT_WARNING)).assertDoesNotExist()
        compose.onNodeWithText("Download").performClick()
        assertTrue(accepted)
    }

    @Test
    fun `SourceLanguageOfferDialog renders combined LLM and Chinese OCR offer with total size and metered warning`() {
        val offer = LanguageSwitch.SourceOffer(
            language = SourceLanguage.CHINESE,
            current = cat,
            model = qwen,
            llmDownloadBytes = 1_073_741_824L,
            ocrModelId = Constants.PP_OCRV6_ZH_MODEL_ID,
            ocrDownloadBytes = 23_014_915L
        )
        var accepted = false

        compose.setContent {
            YomuTheme(DayPaper) {
                SourceLanguageOfferDialog(
                    offer = offer,
                    keep = SourceLanguage.JAPANESE,
                    onAccept = { accepted = true },
                    onDecline = {},
                    onMeteredNetwork = true
                )
            }
        }

        compose.onNodeWithText("Read Chinese?").assertIsDisplayed()
        compose.onNodeWithText(
            "CAT-Translate 1.4B can't read Chinese. Switching to Qwen2.5 1.5B Instruct and adding the Chinese text reader downloads 1.0 GB total."
        ).assertIsDisplayed()
        compose.onNodeWithText(resources.getString(DATA_LIMIT_WARNING)).assertIsDisplayed()
        compose.onNodeWithText("Switch and download").performClick()
        assertTrue(accepted)
    }

    @Test
    fun `combined offer when recommended LLM is already downloaded names only the Chinese reader download size`() {
        val offer = LanguageSwitch.SourceOffer(
            language = SourceLanguage.CHINESE,
            current = cat,
            model = qwen,
            llmDownloadBytes = 0L,
            ocrModelId = Constants.PP_OCRV6_ZH_MODEL_ID,
            ocrDownloadBytes = 23_014_915L
        )

        assertEquals(
            "CAT-Translate 1.4B can't read Chinese. Qwen2.5 1.5B Instruct is already on this phone, and adding the Chinese text reader downloads 22 MB.",
            sourceLanguageOfferText(resources, offer)
        )
    }

    @Test
    fun `languageRowLabel appends pending source language while its download is running`() {
        assertEquals("Japanese → English", languageRowLabel(resources, SourceLanguage.JAPANESE, TargetLanguage.ENGLISH, null))
        assertEquals("Japanese → English", languageRowLabel(resources, SourceLanguage.JAPANESE, TargetLanguage.ENGLISH, SourceLanguage.JAPANESE))
        assertEquals(
            "Japanese → English · Chinese when downloaded",
            languageRowLabel(resources, SourceLanguage.JAPANESE, TargetLanguage.ENGLISH, SourceLanguage.CHINESE)
        )
    }
}
