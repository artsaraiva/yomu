package com.yomu.app.di

import com.yomu.app.ui.navigation.GlossarySection
import com.yomu.app.ui.navigation.TranslatorPageSide
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

/** The sets a translator's module may add to, declared so each is injectable while nothing has added to it yet. */
@Module
@InstallIn(SingletonComponent::class)
interface TranslatorHooksModule {
    /** The Translator page's extra sides (#567); none in this build. */
    @Multibinds
    fun translatorPageSides(): Set<TranslatorPageSide>

    /** Extra sections shown on the Names screen (#738); none in this build. */
    @Multibinds
    fun glossarySections(): Set<GlossarySection>
}
