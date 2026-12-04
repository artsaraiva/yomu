package com.yomu.app.service

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Knows whether one of Yomu's own screens is in front, from the moment it starts until it stops. The application
 * registers it for every screen's lifecycle, so it is right from the first screen on, whenever reading starts.
 */
@Singleton
class YomuScreens @Inject constructor() : Application.ActivityLifecycleCallbacks {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var started = 0
    private var told = false

    /** True while a Yomu screen is started, which covers one shown under a system dialog or beside another app. */
    val inFront: Boolean get() = started > 0

    /** Called on the main thread each time [inFront] changes for good; a screen recreated in place changes nothing. */
    var onChange: ((inFront: Boolean) -> Unit)? = null

    override fun onActivityStarted(activity: Activity) {
        started++
        tell()
    }

    override fun onActivityStopped(activity: Activity) {
        started--
        // A turn of the screen or a theme change stops a screen and starts its replacement in one main-thread step, so
        // whether Yomu has left is known only after that step.
        if (started == 0) mainHandler.post(::tell)
    }

    private fun tell() {
        if (told == inFront) return
        told = inFront
        onChange?.invoke(told)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
