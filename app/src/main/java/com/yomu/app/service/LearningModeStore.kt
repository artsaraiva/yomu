package com.yomu.app.service

import android.content.SharedPreferences
import androidx.annotation.StringRes
import com.yomu.app.R

/** The reader's learning mode switch (#713, ADR-0028): off unless switched on, and off for a wrongly typed stored value. */
class LearningModeStore(private val prefs: SharedPreferences) {

    /** Whether learning mode is on. */
    fun load(): Boolean = runCatching { prefs.getBoolean(KEY, DEFAULT) }.getOrDefault(DEFAULT)

    /** Switches learning mode [on] or off. */
    fun save(on: Boolean) = prefs.edit().putBoolean(KEY, on).apply()

    companion object {
        const val KEY = "learning_mode_enabled"
        const val DEFAULT = false

        /** What the switch does, under its title in Settings. */
        @StringRes
        val DESCRIPTION: Int = R.string.service_learning_mode_description
    }
}
