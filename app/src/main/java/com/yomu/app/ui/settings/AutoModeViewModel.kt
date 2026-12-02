package com.yomu.app.ui.settings

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import com.yomu.app.service.AutoModeStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/**
 * The Settings mirror of the reading panel's auto mode switch (#573), written through to [AutoModeStore]. The panel's
 * switch and a failed page change the stored value too, and Settings shows it at once.
 */
@HiltViewModel
class AutoModeViewModel @Inject constructor(private val prefs: SharedPreferences) : ViewModel() {

    private val store = AutoModeStore(prefs)

    private val _enabled = MutableStateFlow(store.load())
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    // Held in a field: SharedPreferences keeps listeners weakly.
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == AutoModeStore.KEY) _enabled.value = store.load()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(preferenceListener)
    }

    fun setEnabled(enabled: Boolean) {
        store.save(enabled)
        _enabled.value = store.load()
    }

    override fun onCleared() = prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener)
}
