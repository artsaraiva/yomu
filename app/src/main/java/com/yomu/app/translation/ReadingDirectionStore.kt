package com.yomu.app.translation

import android.content.SharedPreferences
import com.yomu.core.Constants
import com.yomu.core.ReadingDirectionPreference
import javax.inject.Inject

/** The reader's reading-direction override (ADR-0027): Auto unless chosen, and Auto again for an unknown or wrongly typed stored value. */
class ReadingDirectionStore @Inject constructor(private val prefs: SharedPreferences) {

    fun load(): ReadingDirectionPreference {
        val stored = runCatching { prefs.getString(Constants.PREF_READING_DIRECTION, null) }.getOrNull()
        return ReadingDirectionPreference.fromCode(stored)
    }

    fun save(preference: ReadingDirectionPreference) =
        prefs.edit().putString(Constants.PREF_READING_DIRECTION, preference.code).apply()
}
