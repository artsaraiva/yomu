package com.yomu.app.ui.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yomu.app.R

// Metered also covers a hotspot or Wi-Fi marked metered, so this doesn't claim mobile data.
@StringRes
internal val DATA_LIMIT_WARNING: Int = R.string.setup_data_limit_warning

/** What the default network may cost: nothing, a data limit (#637), or there is none (#658). */
enum class Connection { Unmetered, Metered, Offline }

/**
 * Tells [onChange] what the default network may cost: once on [start], then on every change until [stop]. Calls come on
 * the main thread.
 */
internal class MeteredNetworkWatch(private val connectivity: ConnectivityManager, private val onChange: (Connection) -> Unit) {
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start() {
        if (callback != null) return
        onChange(
            when {
                connectivity.activeNetwork == null -> Connection.Offline
                connectivity.isActiveNetworkMetered -> Connection.Metered
                else -> Connection.Unmetered
            }
        )
        val watching = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = onChange(
                if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) Connection.Unmetered else Connection.Metered
            )

            // Called only when no other network takes over.
            override fun onLost(network: Network) = onChange(Connection.Offline)
        }
        // Without a handler the calls come on ConnectivityManager's own thread.
        connectivity.registerDefaultNetworkCallback(watching, Handler(Looper.getMainLooper()))
        callback = watching
    }

    fun stop() {
        callback?.let(connectivity::unregisterNetworkCallback)
        callback = null
    }
}

/** Runs a [MeteredNetworkWatch] while this is on screen and its screen is resumed, so a paused app holds no callback. */
@Composable
internal fun WatchMeteredNetwork(onChange: (Connection) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(onChange)
    DisposableEffect(context, lifecycleOwner) {
        val connectivity = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val watch = MeteredNetworkWatch(connectivity) { latest(it) }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> watch.start()
                Lifecycle.Event.ON_PAUSE -> watch.stop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            watch.stop()
        }
    }
}
