package com.yomu.app.db

import androidx.room.*
import com.yomu.app.db.entities.TranslationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM translations ORDER BY createdAt DESC")
    fun getAllTranslations(): Flow<List<TranslationEntity>>
    
    @Query("SELECT * FROM translations WHERE id = :id")
    suspend fun getTranslationById(id: Long): TranslationEntity?

    /** The page saved last in reading session [sessionId], if any. */
    @Query("SELECT * FROM translations WHERE sessionId = :sessionId ORDER BY createdAt DESC, id DESC LIMIT 1")
    suspend fun getLatestTranslation(sessionId: Long): TranslationEntity?
    
    @Insert
    suspend fun insertTranslation(translation: TranslationEntity): Long
    
    @Delete
    suspend fun deleteTranslation(translation: TranslationEntity)

    /** Saves [translation] in place of [replaced], when there is one, in one transaction, so a failure keeps it. */
    @Transaction
    suspend fun replaceTranslation(replaced: TranslationEntity?, translation: TranslationEntity): Long {
        replaced?.let { deleteTranslation(it) }
        return insertTranslation(translation)
    }
    
    @Query("DELETE FROM translations")
    suspend fun clearHistory()
    
    @Query("SELECT COUNT(*) FROM translations")
    suspend fun getTranslationCount(): Int

    @Query("SELECT COUNT(*) FROM translations WHERE createdAt >= :startTimeMs")
    fun getTranslationCountSince(startTimeMs: Long): Flow<Int>
}
