package com.yomu.app.ui.home

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.yomu.app.service.OverlayService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Keeps Home's reading control in step with the overlay service, which announces each start, stop and failure. */
internal class ServiceStateReceiver(private val state: MutableStateFlow<HomeUiState>) : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            // No confirmation card: the reading control already turns to "Reading is on", and a card would push Home down.
            OverlayService.ACTION_SERVICE_STARTED -> state.update { it.copy(isServiceRunning = true, serviceError = false) }
            OverlayService.ACTION_SERVICE_STOPPED -> state.update { it.copy(isServiceRunning = false) }
            OverlayService.ACTION_SERVICE_START_FAILED -> state.update { it.copy(isServiceRunning = false, serviceError = true) }
        }
    }

    /** Listens for the service's broadcasts, which only this app sends; unregister with [Context.unregisterReceiver]. */
    fun register(context: Context) {
        val filter = IntentFilter().apply {
            addAction(OverlayService.ACTION_SERVICE_STARTED)
            addAction(OverlayService.ACTION_SERVICE_STOPPED)
            addAction(OverlayService.ACTION_SERVICE_START_FAILED)
        }
        ContextCompat.registerReceiver(context, this, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** Whether the service runs in the foreground now: broadcasts sent while Home was gone never reached it. */
    @Suppress("DEPRECATION")
    fun isRunning(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == OverlayService::class.java.name && it.foreground
        }
    }
}
