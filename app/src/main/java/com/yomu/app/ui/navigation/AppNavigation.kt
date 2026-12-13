package com.yomu.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.yomu.app.ui.theme.rememberReduceMotion
import androidx.navigation.NavGraph
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yomu.app.ui.theme.ChromeContent
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import com.yomu.app.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yomu.app.translation.AppDestination
import com.yomu.app.translation.NetworkTranslatorEntries
import com.yomu.app.translation.Translator
import com.yomu.app.ui.home.HomeViewModel
import com.yomu.app.ui.home.SetupScreen
import com.yomu.app.ui.theme.PaperLoading
import com.yomu.app.ui.home.HomeScreen
import com.yomu.app.ui.home.RecentScreen
import com.yomu.app.ui.home.rememberStartReading
import androidx.navigation.compose.navigation
import com.yomu.app.ui.settings.AdvancedSettings
import com.yomu.app.ui.settings.SettingsScreen
import com.yomu.app.ui.settings.LanguageOfferDialog
import com.yomu.app.ui.settings.NameGlossarySettings
import com.yomu.app.ui.settings.SavedWordsScreen
import com.yomu.app.ui.settings.SettingsSection
import com.yomu.app.ui.settings.SettingsViewModel
import com.yomu.app.ui.settings.SourceLanguageOfferDialog
import com.yomu.app.ui.settings.TranslatorSettings
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage

private const val SETTINGS_ROOT = "settings/root"

private const val HOME = "home"
private const val SETTINGS = "settings"
private const val RECENT = "recent"
private const val PHONE_MODELS = "settings/translator/phone"

@Composable
fun AppNavigation(
    onRequestScreenCapture: () -> Unit = {},
    languageRequest: TargetLanguage? = null,
    onLanguageRequestHandled: () -> Unit = {},
    sourceLanguageRequest: SourceLanguage? = null,
    onSourceLanguageRequestHandled: () -> Unit = {},
    routeRequest: String? = null,
    onRouteRequestHandled: () -> Unit = {},
    translatorScreens: Set<TranslatorScreen> = emptySet(),
    translatorPageSides: Set<TranslatorPageSide> = emptySet(),
    glossarySections: Set<GlossarySection> = emptySet()
) {
    val viewModel: HomeViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsState()
    // The overlay's language switch opens the app when the choice needs the model offer (#338).
    LaunchedEffect(languageRequest) {
        languageRequest?.let(viewModel::chooseLanguage)
        onLanguageRequestHandled()
    }
    LaunchedEffect(sourceLanguageRequest) {
        sourceLanguageRequest?.let(viewModel::chooseSourceLanguage)
        onSourceLanguageRequestHandled()
    }
    state.languageOffer?.let {
        LanguageOfferDialog(it, state.targetLanguage, viewModel::acceptLanguageOffer, viewModel::declineLanguageOffer)
    }
    state.sourceLanguageOffer?.let {
        SourceLanguageOfferDialog(it, state.sourceLanguage, viewModel::acceptSourceLanguageOffer, viewModel::dismissSourceLanguageOffer, state.onMeteredNetwork)
    }
    // Held here, above setup and Home, so the crash question setup's Start reading asks outlives setup closing (#594).
    val startReading = rememberStartReading(state.crashOffer, viewModel::answerCrashOffer, onRequestScreenCapture)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshEnvironment()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var setupRoute by rememberSaveable { mutableStateOf<String?>(null) }
    if (state.modelsLoading || state.setupVisible) {
        ChromeContent {
            // A translator's screen setup opened, such as the server's (#536); closing it returns to setup.
            val destination = setupRoute?.let(::AppDestination)
            when {
                state.modelsLoading -> PaperLoading(stringResource(R.string.home_getting_ready))
                destination != null -> {
                    BackHandler { setupRoute = null }
                    SetupTranslatorScreen(translatorScreens, destination) { setupRoute = null }
                }
                else -> SetupScreen(state, viewModel, startReading) { setupRoute = it.route }
            }
        }
        return
    }
    val navController = rememberNavController()
    val reduceMotion = rememberReduceMotion()
    // Every destination a translator names opens here; one no screen claims is dropped, since a status line's comes from
    // outside the app (#534).
    val openDestination: (AppDestination) -> Unit = {
        if (navController.graph.hasRoute(it.route)) navController.navigate(it.route) { launchSingleTop = true }
    }
    // Never past Home: a second tap on a back arrow mid-transition would otherwise pop Home and leave nothing drawn.
    val backToHome: () -> Unit = { navController.popBackStack(HOME, inclusive = false) }
    // No navigation bar: Home is the app, Settings and the whole of Recent open from it and return with back (#546).
    ChromeContent {
        NavHost(
            navController = navController,
            startDestination = HOME,
            enterTransition = {
                if (reduceMotion) fadeIn(tween(180))
                else fadeIn(tween(180)) + slideInHorizontally(tween(200)) { it / 12 }
            },
            exitTransition = {
                if (reduceMotion) fadeOut(tween(180))
                else fadeOut(tween(180)) + slideOutHorizontally(tween(200)) { -it / 12 }
            }
        ) {
            composable(HOME) {
                HomeScreen(
                    viewModel, hiltViewModel(), startReading,
                    onOpenSettings = { navController.navigate(SETTINGS) { launchSingleTop = true } },
                    // Home asks for a section only from its phone models' "More models" row, so Translator opens on that side.
                    onOpenSection = {
                        navController.navigate(if (it == SettingsSection.Translator) PHONE_MODELS else it.route) { launchSingleTop = true }
                    },
                    onOpenRecent = { navController.navigate(RECENT) { launchSingleTop = true } },
                    onOpenDestination = openDestination
                )
            }
            composable(RECENT) { RecentScreen(viewModel, backToHome) }
            navigation(startDestination = SETTINGS_ROOT, route = SETTINGS) {
                composable(SETTINGS_ROOT) { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry(SETTINGS) }
                    val settings: SettingsViewModel = hiltViewModel(parent)
                    SettingsScreen(
                        settings, hiltViewModel(), hiltViewModel(), hiltViewModel(),
                        onBack = backToHome,
                        onOpen = { navController.navigate(it.route) { launchSingleTop = true } },
                        onOpenDestination = openDestination
                    )
                }
                // Inside Settings the server's screen is the Translator page turned to its server side (#548); setup,
                // which has its own step for the phone's model, shows the screen its module brings instead.
                val server = NetworkTranslatorEntries.SERVER_SETUP
                val sides = translatorPageSides.toList()
                mapOf(server.route to Translator.NETWORK_ID, PHONE_MODELS to Translator.ON_DEVICE_ID).forEach { (route, side) ->
                    composable(route) { entry ->
                        val parent = remember(entry) { navController.getBackStackEntry(SETTINGS) }
                        TranslatorSettings(hiltViewModel(parent), hiltViewModel(), sides, side, openDestination) { navController.popBackStack() }
                    }
                }
                // The screens translators bring, which their picker entries, Settings rows and failures open (#534).
                translatorScreens.filterNot { it.destination == server }.forEach { screen ->
                    composable(screen.destination.route) { screen.content { navController.popBackStack() } }
                }
                SettingsSection.entries.forEach { section ->
                    composable(section.route) { entry ->
                        // One ViewModel for the whole settings graph, so a download survives leaving its sub-screen.
                        val parent = remember(entry) { navController.getBackStackEntry(SETTINGS) }
                        val settings: SettingsViewModel = hiltViewModel(parent)
                        val onBack: () -> Unit = { navController.popBackStack() }
                        when (section) {
                            SettingsSection.Translator -> TranslatorSettings(settings, hiltViewModel(), sides, openOn = null, openDestination, onBack)
                            SettingsSection.NameGlossary -> NameGlossarySettings(hiltViewModel(), onBack, glossarySections)
                            SettingsSection.SavedWords -> SavedWordsScreen(hiltViewModel(), onBack)
                            SettingsSection.Advanced -> AdvancedSettings(settings, onBack)
                        }
                    }
                }
            }
        }
        // A screen the overlay asked for, such as the one a status-line action opens (#534).
        LaunchedEffect(routeRequest) {
            routeRequest?.let { openDestination(AppDestination(it)) }
            onRouteRequestHandled()
        }
    }
}

/** Whether [route] names a destination anywhere in this graph, nested graphs included. */
private fun NavGraph.hasRoute(route: String): Boolean = any { it.route == route || (it as? NavGraph)?.hasRoute(route) == true }

/** The screen a translator brought for [destination], shown over setup; one no translator brought closes at once. */
@Composable
private fun SetupTranslatorScreen(screens: Set<TranslatorScreen>, destination: AppDestination, onBack: () -> Unit) {
    val screen = screens.find { it.destination == destination }
    if (screen != null) screen.content(onBack) else LaunchedEffect(destination) { onBack() }
}
