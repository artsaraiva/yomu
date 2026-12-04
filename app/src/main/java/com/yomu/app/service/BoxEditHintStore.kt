package com.yomu.app.service

import android.content.SharedPreferences

/**
 * Whether the reader has yet to learn that a kept box can be moved and resized (#608): the hint is due on every box
 * drawn until the box layer first opens one for an edit, and due again for a wrongly typed stored value.
 */
class BoxEditHintStore(private val prefs: SharedPreferences) {

    fun due(): Boolean = !runCatching { prefs.getBoolean(KEY, false) }.getOrDefault(false)

    fun editOpened() = prefs.edit().putBoolean(KEY, true).apply()

    companion object {
        const val KEY = "has_opened_box_edit"
    }
}
