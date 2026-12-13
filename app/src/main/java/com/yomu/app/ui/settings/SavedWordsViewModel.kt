package com.yomu.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yomu.app.db.SavedWordDao
import com.yomu.app.db.entities.SavedWordEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The Saved words screen (#716): the words the reader saved from the card, newest first, and deleting one. */
@HiltViewModel
class SavedWordsViewModel @Inject constructor(private val savedWords: SavedWordDao) : ViewModel() {

    /** The saved words, newest first, kept current as the card saves more; null until they first load. */
    val words: StateFlow<List<SavedWordEntity>?> = savedWords.savedWords().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Deletes [word] from the saved words. */
    fun delete(word: SavedWordEntity) {
        viewModelScope.launch { savedWords.delete(word) }
    }
}
