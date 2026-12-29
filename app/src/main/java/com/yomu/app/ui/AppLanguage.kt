package com.yomu.app.ui

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * The six languages Yomu's own UI is translated into (#743, #746). Each carries its BCP-47 [tag] (matching
 * `localeFilters` in `app/build.gradle.kts`) and its [nativeName] (endonym) so a reader who switched to an unfamiliar
 * language can always find their own.
 */
enum class AppLanguage(val tag: String, val nativeName: String) {
    ENGLISH("en", "English"),
    BRAZILIAN_PORTUGUESE("pt-BR", "Português (Brasil)"),
    SPANISH("es", "Español"),
    FRENCH("fr", "Français"),
    GERMAN("de", "Deutsch"),
    RUSSIAN("ru", "Русский");

    companion object {
        /** Resolves a BCP-47 tag (exact or regional variant such as `pt_br` or `en-US`) to its [AppLanguage], or null. */
        fun fromTag(tag: String?): AppLanguage? {
            if (tag.isNullOrBlank()) return null
            val normalized = tag.trim().replace('_', '-').lowercase(Locale.ROOT)
            entries.firstOrNull { it.tag.lowercase(Locale.ROOT) == normalized }?.let { return it }
            val primary = normalized.substringBefore('-')
            return entries.firstOrNull { it.tag.substringBefore('-').lowercase(Locale.ROOT) == primary }
        }
    }
}

/**
 * Reads and applies Yomu's per-app UI language (#746).
 *
 * - On Android 13+ (API 33+), delegates to [LocaleManager.setApplicationLocales], staying in sync with Android's
 *   system per-app language setting and updating the activity, overlay service, and notification automatically.
 * - On Android 8–12 (API 26–32), persists the chosen tag in a dedicated [SharedPreferences] file read by [wrap] from
 *   `attachBaseContext`, and recreates the activity on change.
 */
object AppLocale {
    private const val PREFS_FILE = "yomu_app_locale"
    private const val KEY_LANGUAGE = "app_language"

    /** The chosen UI language, or null when following the system default. */
    fun current(context: Context): AppLanguage? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (locales == null || locales.isEmpty) return null
            return AppLanguage.fromTag(locales.get(0)?.toLanguageTag())
        }
        val stored = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE).getString(KEY_LANGUAGE, null)
        return AppLanguage.fromTag(stored)
    }

    /** Applies [language] (or system default when null) to the app. */
    fun apply(context: Context, language: AppLanguage?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val manager = context.getSystemService(LocaleManager::class.java) ?: return
            manager.applicationLocales = language?.let { LocaleList.forLanguageTags(it.tag) } ?: LocaleList.getEmptyLocaleList()
            return
        }
        val edit = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE).edit()
        if (language == null) edit.remove(KEY_LANGUAGE) else edit.putString(KEY_LANGUAGE, language.tag)
        edit.commit()
        if (language != null) Locale.setDefault(Locale.forLanguageTag(language.tag))
        context.findActivity()?.recreate()
    }

    /** Wraps [base] in `attachBaseContext` on Android 8–12 when a non-default UI language is stored; no-op on 13+. */
    fun wrap(base: Context): Context = localized(base, setDefault = true)

    /** For singletons that outlive a language change. Reading a label must not change the process locale. */
    fun resources(base: Context): Resources = localized(base, setDefault = false).resources

    private fun localized(base: Context, setDefault: Boolean): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val language = current(base) ?: return base
        val locale = Locale.forLanguageTag(language.tag)
        if (setDefault) Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply {
            setLocales(LocaleList(locale))
        }
        return base.createConfigurationContext(config)
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
