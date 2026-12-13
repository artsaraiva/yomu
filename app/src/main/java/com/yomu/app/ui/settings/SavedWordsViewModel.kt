package com.yomu.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yomu.app.db.SavedWordDao
import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.app.export.AnkiSend
import com.yomu.app.export.AnkiSender
import com.yomu.app.export.ankiFile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The Saved words screen (#716): the words the reader saved from the card, newest first, deleting one, and sending them
 * to Anki (#717).
 */
@HiltViewModel
class SavedWordsViewModel @Inject constructor(
    private val savedWords: SavedWordDao,
    private val anki: AnkiSender
) : ViewModel() {

    /** The saved words, newest first, kept current as the card saves more; null until they first load. */
    val words: StateFlow<List<SavedWordEntity>?> = savedWords.savedWords().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _ankiSend = MutableStateFlow<AnkiSend?>(null)

    /** What came of the last Send to Anki, until the reader dismisses it; null when there's nothing to show. */
    val ankiSend: StateFlow<AnkiSend?> = _ankiSend.asStateFlow()

    /** Deletes [word] from the saved words. */
    fun delete(word: SavedWordEntity) {
        viewModelScope.launch { savedWords.delete(word) }
    }

    /** Sends every saved word to AnkiDroid; [ankiSend] gives the result, [AnkiSend.NeedsPermission] if it must ask first. */
    fun sendToAnki() {
        viewModelScope.launch { _ankiSend.value = anki.send(savedWords.savedWords().first()) }
    }

    /**
     * The reader's answer to AnkiDroid's permission: sends again if [granted]. AnkiDroid still refusing then is a failure,
     * so the screen never asks twice in a row.
     */
    fun ankiPermissionAnswered(granted: Boolean) {
        if (!granted) {
            _ankiSend.value = AnkiSend.Refused
            return
        }
        _ankiSend.value = null
        viewModelScope.launch {
            val result = anki.send(savedWords.savedWords().first())
            _ankiSend.value = if (result == AnkiSend.NeedsPermission) AnkiSend.Failed else result
        }
    }

    /** Forgets the last Send to Anki result once the reader has read it. */
    fun dismissAnkiSend() {
        _ankiSend.value = null
    }

    /** Every saved word as an Anki import file's text. */
    suspend fun ankiFile(): String = ankiFile(savedWords.savedWords().first())
}
