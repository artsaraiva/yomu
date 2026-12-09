package com.yomu.app.ui.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * Tells [onChange] whether the default network may have a data limit (#637): once on [start], from
 * [ConnectivityManager.isActiveNetworkMetered], then on every change until [stop]. Calls come on the main thread.
 */
internal class MeteredNetworkWatch(private val connectivity: ConnectivityManager, private val onChange: (Boolean) -> Unit) {
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start() {
        if (callback != null) return
        onChange(connectivity.isActiveNetworkMetered)
        val watching = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) =
                onChange(!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))

            // Called only when no other network takes over; with none, Android's own answer is metered.
            override fun onLost(network: Network) = onChange(true)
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
internal fun WatchMeteredNetwork(onChange: (Boolean) -> Unit) {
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
