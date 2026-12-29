package com.yomu.app.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.translation.AppDestination
import com.yomu.app.translation.TranslatorHomeAction
import com.yomu.app.ui.settings.SaveToRecentViewModel
import com.yomu.app.ui.theme.YomuTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class HomeHeaderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `large text leaves Settings and a long translator action independently usable`() {
        val action = TranslatorHomeAction("Set up your server", AppDestination("settings/server"))
        val home = Mockito.mock(HomeViewModel::class.java)
        val recent = Mockito.mock(SaveToRecentViewModel::class.java)
        Mockito.`when`(home.uiState).thenReturn(MutableStateFlow(HomeUiState(homeAction = action)))
        Mockito.`when`(recent.enabled).thenReturn(MutableStateFlow(true))
        var settings = 0
        var opened: AppDestination? = null
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                YomuTheme {
                    Box(Modifier.width(288.dp)) {
                        HomeScreen(home, recent, {}, { settings++ }, {}, {}, { opened = it })
                    }
                }
            }
        }
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.home_settings))
            .assertIsDisplayed().assertWidthIsAtLeast(48.dp).performClick()
        compose.onNodeWithText(action.label).assertIsDisplayed().performClick()
        assertEquals(1, settings)
        assertEquals(action.destination, opened)
    }
}
