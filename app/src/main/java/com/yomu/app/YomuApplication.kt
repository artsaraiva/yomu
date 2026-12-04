package com.yomu.app

import android.app.Application
import com.yomu.app.service.CrashNet
import com.yomu.app.service.YomuScreens
import dagger.hilt.android.HiltAndroidApp
import java.security.KeyStore
import javax.inject.Inject

@HiltAndroidApp
class YomuApplication : Application() {
    @Inject lateinit var crashNet: CrashNet
    @Inject lateinit var yomuScreens: YomuScreens

    override fun onCreate() {
        super.onCreate()
        clearRetiredHfToken()
        // Every process start, before any model loads: a phone model that closed the last process is offered a smaller one (#594).
        crashNet.checkLastRun()
        // Before the first screen starts, so reading knows whether one is in front whenever it begins (#617).
        registerActivityLifecycleCallbacks(yomuScreens)
    }

    // #187: the HuggingFace sign-in is gone; drop any token an earlier build persisted. Both calls
    // are no-ops once nothing is left.
    private fun clearRetiredHfToken() {
        deleteSharedPreferences("hf_auth")
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("yomu_hf_token_v1") }
    }
}
