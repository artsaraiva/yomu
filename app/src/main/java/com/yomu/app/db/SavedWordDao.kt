package com.yomu.app.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.yomu.app.db.entities.SavedWordEntity
import kotlinx.coroutines.flow.Flow

/** The reader's saved words (#716): the card saves them, the Saved words screen lists and deletes them. */
@Dao
interface SavedWordDao {
    /** Every saved word, newest first, emitted again whenever one is saved or deleted. */
    @Query("SELECT * FROM saved_words ORDER BY savedAt DESC")
    fun savedWords(): Flow<List<SavedWordEntity>>

    /** Saves [word], in place of the saved word with the same dictionary form and reading if there is one. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(word: SavedWordEntity)

    /** Deletes [word], found by its dictionary form and reading. */
    @Delete
    suspend fun delete(word: SavedWordEntity)
}
