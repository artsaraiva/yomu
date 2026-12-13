package com.yomu.app.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.yomu.app.ui.theme.YomuTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** About reaches the JMdict acknowledgement on a screen of its own, as EDRDG asks (#710), with the tokenizer's credits. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp")
class AboutSheetTest {
    @get:Rule val compose = createComposeRule()
    private val opened = mutableListOf<String>()

    @Test
    fun `the dictionary row opens the acknowledgement`() {
        show()

        compose.onNodeWithText("Dictionary").performClick()

        compose.onNodeWithText("Electronic Dictionary Research and Development Group", substring = true).assertIsDisplayed()
    }

    @Test
    fun `the acknowledgement links the licence and the project`() {
        show()
        compose.onNodeWithText("Dictionary").performClick()

        compose.onNodeWithText("Licence").performScrollTo().performClick()
        compose.onNodeWithText("JMdict project").performScrollTo().performClick()

        assertEquals(listOf(EDRDG_LICENCE, JMDICT_PROJECT), opened)
    }

    @Test
    fun `the acknowledgement credits the tokenizer and its dictionary`() {
        show()
        compose.onNodeWithText("Dictionary").performClick()

        compose.onNodeWithText("Kuromoji").performScrollTo().performClick()
        compose.onNodeWithText("IPADIC notice").performScrollTo().performClick()

        assertEquals(listOf(KUROMOJI_PROJECT, IPADIC_NOTICE), opened)
    }

    @Test
    fun `About credits the AnkiDroid API library and links it`() {
        show()

        compose.onNodeWithText("AnkiDroid API").performScrollTo().performClick()

        assertEquals(listOf(ANKIDROID_API), opened)
    }

    private fun show() {
        val uri = object : UriHandler {
            override fun openUri(uri: String) { opened += uri }
        }
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides uri) { YomuTheme { AboutSheet(onDismiss = {}) } }
        }
    }
}
