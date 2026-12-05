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

    @Query("SELECT * FROM translations WHERE bubbleCount BETWEEN :fewest AND :most")
    suspend fun getTranslationsWithBubbleCounts(fewest: Int, most: Int): List<TranslationEntity>
    
    @Insert
    suspend fun insertTranslation(translation: TranslationEntity): Long
    
    @Delete
    suspend fun deleteTranslation(translation: TranslationEntity)

    @Query("DELETE FROM translations WHERE id IN (:ids)")
    suspend fun deleteTranslations(ids: List<Long>)

    /** Saves [translation] in place of the pages [replacedIds] names, in one transaction, so a failure keeps them. */
    @Transaction
    suspend fun replaceTranslations(replacedIds: List<Long>, translation: TranslationEntity): Long {
        deleteTranslations(replacedIds)
        return insertTranslation(translation)
    }
    
    @Query("DELETE FROM translations")
    suspend fun clearHistory()
    
    @Query("SELECT COUNT(*) FROM translations")
    suspend fun getTranslationCount(): Int

    @Query("SELECT COUNT(*) FROM translations WHERE createdAt >= :startTimeMs")
    fun getTranslationCountSince(startTimeMs: Long): Flow<Int>
}
