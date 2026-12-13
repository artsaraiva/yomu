package com.yomu.app.service

import android.content.SharedPreferences
import androidx.annotation.StringRes
import com.yomu.app.R

/** The reader's auto mode switch (#573): off unless switched on, and off for a wrongly typed stored value. */
class AutoModeStore(private val prefs: SharedPreferences) {

    fun load(): Boolean = runCatching { prefs.getBoolean(KEY, DEFAULT) }.getOrDefault(DEFAULT)

    fun save(on: Boolean) = prefs.edit().putBoolean(KEY, on).apply()

    companion object {
        const val KEY = "auto_mode_enabled"
        const val DEFAULT = false

        /** What the switch does, and, while [onServer], that every page it sends counts as a request to the reader's server. */
        @StringRes
        fun description(onServer: Boolean): Int =
            if (onServer) R.string.service_auto_mode_description_on_server else R.string.service_auto_mode_description
    }
}
