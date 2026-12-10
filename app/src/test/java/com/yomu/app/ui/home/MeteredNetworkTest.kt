package com.yomu.app.ui.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

/** Setup's data-limit warning follows the network while the kit step is on screen (#637), offline told apart (#658). */
@RunWith(RobolectricTestRunner::class)
class MeteredNetworkTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val connectivity =
        RuntimeEnvironment.getApplication().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val callbacks get() = shadowOf(connectivity).networkCallbacks

    private fun capabilities(unmetered: Boolean): NetworkCapabilities = ShadowNetworkCapabilities.newInstance().also {
        if (unmetered) shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    @Test
    fun `starting reports whether the network is metered now, then each change of the default network`() {
        val reports = mutableListOf<Connection>()
        val watch = MeteredNetworkWatch(connectivity) { reports += it }

        watch.start()
        val network = ShadowNetwork.newInstance(1)
        callbacks.single().onCapabilitiesChanged(network, capabilities(unmetered = false))
        callbacks.single().onCapabilitiesChanged(network, capabilities(unmetered = true))

        val now = if (connectivity.isActiveNetworkMetered) Connection.Metered else Connection.Unmetered
        assertEquals(listOf(now, Connection.Metered, Connection.Unmetered), reports)
    }

    @Test
    fun `starting with no network reports offline`() {
        shadowOf(connectivity).setDefaultNetworkActive(false)
        shadowOf(connectivity).setActiveNetworkInfo(null)
        val reports = mutableListOf<Connection>()

        MeteredNetworkWatch(connectivity) { reports += it }.start()

        assertEquals(listOf(Connection.Offline), reports)
    }

    @Test
    fun `losing the default network with none to take over reports offline`() {
        val reports = mutableListOf<Connection>()
        val watch = MeteredNetworkWatch(connectivity) { reports += it }
        watch.start()

        callbacks.single().onLost(ShadowNetwork.newInstance(1))

        assertEquals(Connection.Offline, reports.last())
    }

    @Test
    fun `stopping unregisters the callback, and starting twice registers it once`() {
        val watch = MeteredNetworkWatch(connectivity) {}

        watch.start()
        watch.start()
        assertEquals(1, callbacks.size)
        watch.stop()
        watch.stop()

        assertEquals(0, callbacks.size)
    }

    @Test
    fun `the watch holds a callback only while its screen is resumed and it is on screen`() {
        var shown by mutableStateOf(true)
        compose.setContent { if (shown) WatchMeteredNetwork {} }
        compose.waitForIdle()
        assertEquals(1, callbacks.size)

        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        assertEquals(0, callbacks.size)

        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertEquals(1, callbacks.size)

        shown = false
        compose.waitForIdle()
        assertEquals(0, callbacks.size)
    }
}
