package com.yomu.app.service

import android.content.SharedPreferences

/**
 * The picker's "Show all models" switch (#593): off unless turned on, so the picker opens on the [shortList], and off
 * for a wrongly typed stored value. Setup and Settings read the same one.
 */
class ShowAllModelsStore(private val prefs: SharedPreferences) {

    fun load(): Boolean = runCatching { prefs.getBoolean(KEY, DEFAULT) }.getOrDefault(DEFAULT)

    fun save(on: Boolean) = prefs.edit().putBoolean(KEY, on).apply()

    companion object {
        const val KEY = "show_all_models"
        const val DEFAULT = false
    }
}
