package com.yomu.app.export

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.ichi2.anki.api.AddContentApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [AnkiDroid] through AnkiDroid's own API library, its calls off the main thread since each is a provider query. */
class AnkiDroidContentApi(private val context: Context) : AnkiDroid {
    private val api by lazy { AddContentApi(context) }

    override fun isInstalled(): Boolean = AddContentApi.getAnkiDroidPackageName(context) != null

    override fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    override suspend fun decks(): Map<Long, String> = io { api.deckList.orEmpty() }

    override suspend fun addDeck(name: String): Long? = io { api.addNewDeck(name) }

    override suspend fun noteTypes(): Map<Long, String> = io { api.modelList.orEmpty() }

    override suspend fun addNoteType(type: AnkiNoteType, deckId: Long): Long? = io {
        api.addNewCustomModel(
            type.name,
            type.fields.toTypedArray(),
            arrayOf(type.cardName),
            arrayOf(type.front),
            arrayOf(type.back),
            type.css,
            deckId,
            0
        )
    }

    override suspend fun firstFieldsInAnki(noteTypeId: Long, firstFields: List<String>): Set<String> = io {
        val found = api.findDuplicateNotes(noteTypeId, firstFields)
        if (found == null) emptySet() else firstFields.filterIndexed { index, _ -> !found.get(index).isNullOrEmpty() }.toSet()
    }

    override suspend fun addNotes(noteTypeId: Long, deckId: Long, notes: List<List<String>>, tags: Set<String>): Int = io {
        api.addNotes(noteTypeId, deckId, notes.map { it.toTypedArray() }, notes.map { tags })
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    companion object {
        /** AnkiDroid's runtime permission to add notes, which the Saved words screen asks for. */
        const val PERMISSION: String = AddContentApi.READ_WRITE_PERMISSION
    }
}
