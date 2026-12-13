package com.yomu.app.di

import android.content.Context
import com.yomu.app.export.AnkiDroid
import com.yomu.app.export.AnkiDroidContentApi
import com.yomu.core.learning.Dictionary
import com.yomu.core.learning.WordBreakdown
import com.yomu.learning.JapaneseWordBreakdown
import com.yomu.learning.JmdictDictionary
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Learning mode's dictionary and word breakdown (ADR-0028), neither opening a file until first used, and AnkiDroid for
 * sending saved words.
 */
@Module
@InstallIn(SingletonComponent::class)
object LearningModule {
    /** One per process: it keeps the bundled JMdict database open once read. */
    @Provides
    @Singleton
    fun provideDictionary(@ApplicationContext context: Context): Dictionary = JmdictDictionary(context)

    /** One per process: it keeps its tokenizer, tens of MB, once built. */
    @Provides
    @Singleton
    fun provideWordBreakdown(dictionary: Dictionary): WordBreakdown = JapaneseWordBreakdown(dictionary)

    /** AnkiDroid's API, which looks for AnkiDroid only when the reader sends words to it. */
    @Provides
    fun provideAnkiDroid(@ApplicationContext context: Context): AnkiDroid = AnkiDroidContentApi(context)
}
