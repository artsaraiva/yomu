package com.yomu.app

import android.content.SharedPreferences
import javax.inject.Inject
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import com.yomu.core.Constants
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.app.ui.theme.*
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.yomu.app.service.OverlayService
import com.yomu.app.ui.AppLocale
import com.yomu.app.ui.navigation.AppNavigation
import com.yomu.app.ui.navigation.GlossarySection
import com.yomu.app.ui.navigation.TranslatorPageSide
import com.yomu.app.ui.navigation.TranslatorScreen
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var sharedPreferences: SharedPreferences
    @Inject lateinit var translatorScreens: Set<@JvmSuppressWildcards TranslatorScreen>
    @Inject lateinit var translatorPageSides: Set<@JvmSuppressWildcards TranslatorPageSide>
    @Inject lateinit var glossarySections: Set<@JvmSuppressWildcards GlossarySection>

    /** A language the overlay's switch asked for, waiting for Home to offer the model it needs (#338, ADR-0027). */
    private var languageRequest by mutableStateOf<TargetLanguage?>(null)
    private var sourceLanguageRequest by mutableStateOf<SourceLanguage?>(null)
    private var routeRequest by mutableStateOf<String?>(null)

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            startOverlayService(data, result.resultCode)
        }
    }

    private fun startOverlayService(data: Intent, resultCode: Int) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                getString(R.string.home_allow_overlay_toast),
                Toast.LENGTH_SHORT
            ).show()
            val overlayIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(overlayIntent)
            return
        }

        val intent = Intent(this, OverlayService::class.java).apply {
            putExtra(OverlayService.EXTRA_MEDIA_PROJECTION_DATA, data)
            putExtra(OverlayService.EXTRA_RESULT_CODE, resultCode)
        }
        ContextCompat.startForegroundService(this, intent)
    }

    fun launchScreenCaptureConsent() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                getString(R.string.home_allow_overlay_toast),
                Toast.LENGTH_SHORT
            ).show()
            val overlayIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(overlayIntent)
            return
        }

        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            languageRequest = intent.languageRequest()
            sourceLanguageRequest = intent.sourceLanguageRequest()
            routeRequest = intent.getStringExtra(EXTRA_ROUTE)
        }

        setContent {
            var theme by remember { mutableStateOf(sharedPreferences.getString(Constants.PREF_THEME, "system") ?: "system") }
            DisposableEffect(sharedPreferences) {
                val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
                    if (key == Constants.PREF_THEME) theme = prefs.getString(key, "system") ?: "system"
                }
                sharedPreferences.registerOnSharedPreferenceChangeListener(listener)
                onDispose { sharedPreferences.unregisterOnSharedPreferenceChangeListener(listener) }
            }
            val mode = resolveThemeMode(theme, isSystemInDarkTheme())
            val colors = if (mode == ThemeMode.Night) NightPaper else DayPaper
            // Clear bars over the paper, their icons in the theme's ink. The window's own background follows too, since
            // the one its theme gave it is the system's paper, not a theme the reader picked in Settings (#616).
            SideEffect {
                val bars = if (mode == ThemeMode.Day) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                window.setBackgroundDrawable(ColorDrawable(colors.paper))
            }
            YomuTheme(colors = colors) {
                AppNavigation(
                    onRequestScreenCapture = { launchScreenCaptureConsent() },
                    languageRequest = languageRequest,
                    onLanguageRequestHandled = { languageRequest = null },
                    sourceLanguageRequest = sourceLanguageRequest,
                    onSourceLanguageRequestHandled = { sourceLanguageRequest = null },
                    routeRequest = routeRequest,
                    onRouteRequestHandled = { routeRequest = null },
                    translatorScreens = translatorScreens,
                    translatorPageSides = translatorPageSides,
                    glossarySections = glossarySections
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        languageRequest = intent.languageRequest()
        sourceLanguageRequest = intent.sourceLanguageRequest()
        routeRequest = intent.getStringExtra(EXTRA_ROUTE)
    }

    private fun Intent.languageRequest(): TargetLanguage? = TargetLanguage.fromCode(getStringExtra(EXTRA_TARGET_LANGUAGE))

    private fun Intent.sourceLanguageRequest(): SourceLanguage? = parseSourceLanguageExtra(getStringExtra(EXTRA_SOURCE_LANGUAGE))

    companion object {
        const val EXTRA_TARGET_LANGUAGE = "target_language"
        const val EXTRA_SOURCE_LANGUAGE = Constants.PREF_SOURCE_LANGUAGE

        /** A screen to open, by navigation route, such as the one a status-line action names (#534). */
        const val EXTRA_ROUTE = "route"
    }
}

/** Parses an explicit source-language intent extra, returning null when absent or unrecognized. */
internal fun parseSourceLanguageExtra(code: String?): SourceLanguage? =
    code?.let { c -> SourceLanguage.entries.firstOrNull { it.code == c } }
