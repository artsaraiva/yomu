package com.yomu.app.ui.settings

import android.app.LocaleManager
import android.os.LocaleList
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.yomu.app.R
import com.yomu.app.ui.AppLanguage
import com.yomu.app.ui.AppLocale
import com.yomu.app.ui.theme.YomuTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** In-app UI language picker (#746): tag matching, persistence/LocaleManager, context wrapping, and sheet UI. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AppLanguageTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = RuntimeEnvironment.getApplication()

    @Test
    fun `fromTag resolves exact BCP-47 tags, regional variants, and returns null for unknown or blank`() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en-US"))
        assertEquals(AppLanguage.BRAZILIAN_PORTUGUESE, AppLanguage.fromTag("pt-BR"))
        assertEquals(AppLanguage.BRAZILIAN_PORTUGUESE, AppLanguage.fromTag("pt_br"))
        assertEquals(AppLanguage.BRAZILIAN_PORTUGUESE, AppLanguage.fromTag("pt"))
        assertEquals(AppLanguage.SPANISH, AppLanguage.fromTag("es-419"))
        assertEquals(AppLanguage.FRENCH, AppLanguage.fromTag("fr-CA"))
        assertEquals(AppLanguage.GERMAN, AppLanguage.fromTag("de"))
        assertEquals(AppLanguage.RUSSIAN, AppLanguage.fromTag("ru-RU"))
        assertNull(AppLanguage.fromTag(null))
        assertNull(AppLanguage.fromTag(""))
        assertNull(AppLanguage.fromTag("ja"))
    }

    @Test
    fun `on Android 12 and below, apply stores the language and wrap updates the context locale`() {
        assertNull(AppLocale.current(app))

        AppLocale.apply(app, AppLanguage.BRAZILIAN_PORTUGUESE)
        assertEquals(AppLanguage.BRAZILIAN_PORTUGUESE, AppLocale.current(app))
        val wrapped = AppLocale.wrap(app)
        assertEquals("pt-BR", wrapped.resources.configuration.locales[0].toLanguageTag())

        AppLocale.apply(app, null)
        assertNull(AppLocale.current(app))
    }

    @Test
    @Config(sdk = [33])
    fun `on Android 13+, apply and current use LocaleManager`() {
        val manager = app.getSystemService(LocaleManager::class.java)
        manager.applicationLocales = LocaleList.getEmptyLocaleList()
        assertNull(AppLocale.current(app))

        AppLocale.apply(app, AppLanguage.SPANISH)
        assertEquals("es", manager.applicationLocales[0].toLanguageTag())
        assertEquals(AppLanguage.SPANISH, AppLocale.current(app))

        AppLocale.apply(app, null)
        assertEquals(0, manager.applicationLocales.size())
        assertNull(AppLocale.current(app))
    }

    @Test
    fun `AppLanguageSheet lists System default and all six native names, and picks one`() {
        var picked: AppLanguage? = AppLanguage.GERMAN
        var dismissed = 0
        compose.setContent {
            YomuTheme {
                AppLanguageSheet(
                    selected = AppLanguage.GERMAN,
                    onChoose = { picked = it },
                    onDismiss = { dismissed++ }
                )
            }
        }

        val systemDefault = app.getString(R.string.settings_app_language_system)
        compose.onNodeWithText(systemDefault).assertExists()
        AppLanguage.entries.forEach { compose.onNodeWithText(it.nativeName).assertExists() }

        compose.onNodeWithText("Español").performClick()
        assertEquals(AppLanguage.SPANISH, picked)
        assertEquals(1, dismissed)
    }

    @Test
    fun `AppLanguageSheet selects System default as null`() {
        var picked: AppLanguage? = AppLanguage.FRENCH
        compose.setContent {
            YomuTheme {
                AppLanguageSheet(selected = AppLanguage.FRENCH, onChoose = { picked = it }, onDismiss = {})
            }
        }

        compose.onNodeWithText(app.getString(R.string.settings_app_language_system)).performClick()
        assertNull(picked)
    }
}
