package com.yomu.app.service

import android.content.SharedPreferences

/** The reader's auto mode switch (#573): off unless switched on, and off for a wrongly typed stored value. */
class AutoModeStore(private val prefs: SharedPreferences) {

    fun load(): Boolean = runCatching { prefs.getBoolean(KEY, DEFAULT) }.getOrDefault(DEFAULT)

    fun save(on: Boolean) = prefs.edit().putBoolean(KEY, on).apply()

    companion object {
        const val KEY = "auto_mode_enabled"
        const val DEFAULT = false

        /** The status line's last word on a page that failed while auto mode was on, which switches it off. */
        const val OFF_NOTICE = "Auto mode is off"

        /** What the switch does, and, while [onServer], that every page it sends counts as a request to the reader's server. */
        fun description(onServer: Boolean): String =
            "Translates each new page once the screen is still." + if (onServer) "\nEach page you turn is sent to your server." else ""
    }
}
