package com.yomu.app.db

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.app.db.entities.TranslationEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** An installed database moving to the current version keeps what it held. */
@RunWith(RobolectricTestRunner::class)
class AppDatabaseMigrationTest {
    private val context = RuntimeEnvironment.getApplication()

    @After
    fun delete() {
        context.deleteDatabase(NAME)
    }

    @Test
    fun `a version 4 database keeps its Recent pages and gains an empty saved words table`() = runBlocking {
        versionFourWithOnePage()

        // No destructive fallback here, so a missing or wrong migration fails instead of wiping the pages.
        val database = Room.databaseBuilder(context, AppDatabase::class.java, NAME)
            .addMigrations(AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5).allowMainThreadQueries().build()
        try {
            assertEquals(listOf("[0] あ → A"), database.historyDao().getAllTranslations().first().map { it.translatedText })
            assertEquals(emptyList<SavedWordEntity>(), database.savedWordDao().savedWords().first())
            val word = SavedWordEntity("本", "ほん", emptyList(), 1522150, "本を読んだ。", "I read a book.", "ja", 1)
            database.savedWordDao().save(word)
            assertEquals(listOf(word), database.savedWordDao().savedWords().first())
        } finally {
            database.close()
        }
    }

    /**
     * Writes a database as version 4 left it: Room builds today's schema with one Recent page, then the saved words
     * table is dropped and the version set back to 4, so the schema matches version 4's without copying its SQL here.
     */
    private fun versionFourWithOnePage() = runBlocking {
        val current = Room.databaseBuilder(context, AppDatabase::class.java, NAME).allowMainThreadQueries().build()
        current.historyDao().insertTranslation(
            TranslationEntity(
                sourceImagePath = "", translatedText = "[0] あ → A", sourceLanguage = "ja", targetLanguage = "en",
                bubbleCount = 1, translationTimeMs = 10L, createdAt = 1
            )
        )
        current.close()
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(NAME).callback(object : SupportSQLiteOpenHelper.Callback(5) {
                override fun onCreate(db: SupportSQLiteDatabase) = Unit
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build()
        )
        helper.writableDatabase.apply {
            execSQL("DROP TABLE saved_words")
            version = 4
        }
        helper.close()
    }

    private companion object {
        const val NAME = "migration-test.db"
    }
}
