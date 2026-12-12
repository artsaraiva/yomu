package com.yomu.app.ui.settings

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import com.yomu.app.service.LearningModeStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/** The Settings switch for learning mode (#713), written through to [LearningModeStore]; a card reads it as it opens. */
@HiltViewModel
class LearningModeViewModel @Inject constructor(prefs: SharedPreferences) : ViewModel() {

    private val store = LearningModeStore(prefs)

    private val _enabled = MutableStateFlow(store.load())
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    /** Switches learning mode on or off and shows it at once. */
    fun setEnabled(enabled: Boolean) {
        store.save(enabled)
        _enabled.value = store.load()
    }
}
