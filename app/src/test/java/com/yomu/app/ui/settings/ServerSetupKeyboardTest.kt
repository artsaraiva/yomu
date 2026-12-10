package com.yomu.app.ui.settings

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.yomu.app.translation.MapSharedPreferences
import com.yomu.app.translation.ServerSettingsStore
import com.yomu.app.ui.theme.YomuTheme
import com.yomu.ml.ConnectFailure
import com.yomu.ml.ServerModelList
import javax.crypto.KeyGenerator
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * With the keyboard up on a short screen there is room for about one field (#644), so the keyboard itself moves from
 * the address to the key and connects.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w640dp-h360dp")
class ServerSetupKeyboardTest {
    @get:Rule val compose = createComposeRule()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val viewModel = ProvidersViewModel(
        ServerSettingsStore(MapSharedPreferences(), MapSharedPreferences()) { key }, ServerModelList(OkHttpClient())
    )

    @Test
    fun `the keyboard's action key goes from the address to the key, then connects`() {
        compose.setContent { YomuTheme { ServerSetupScreen(viewModel, onBack = {}) } }
        val address = compose.onNode(hasSetTextAction() and hasText("Server address"))
        address.performClick()
        address.performTextInput("not an address")
        address.performImeAction()
        val apiKey = compose.onNode(hasSetTextAction() and hasText("API key (optional)"))
        apiKey.assertIsFocused()
        apiKey.performImeAction()
        compose.waitForIdle()
        assertEquals(ServerConnection.Failed(ConnectFailure.NOT_AN_ADDRESS), viewModel.state.value.connection)
        // The keyboard goes, so what Connect says, and the server's models, show under the button.
        apiKey.assertIsNotFocused()
    }

    @Test
    fun `Go with no address does nothing`() {
        compose.setContent { YomuTheme { ServerSetupScreen(viewModel, onBack = {}) } }
        val apiKey = compose.onNode(hasSetTextAction() and hasText("API key (optional)"))
        apiKey.performClick()
        apiKey.performImeAction()
        compose.waitForIdle()
        assertEquals(ServerConnection.NotConnected, viewModel.state.value.connection)
        apiKey.assertIsFocused()
    }
}
