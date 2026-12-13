package com.yomu.app.di

import com.yomu.app.overlay.CardAction
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

/**
 * The bubble card's extra actions (#736): a module adds one with `@IntoSet`, next to whatever it needs injected, and the
 * card draws it after the built-in ones. Declared so the set is injectable while nothing has added to it.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface CardActionsModule {
    @Multibinds
    fun cardActions(): Set<CardAction>
}
