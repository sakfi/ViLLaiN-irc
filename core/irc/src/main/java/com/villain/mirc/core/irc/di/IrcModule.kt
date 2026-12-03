package com.villain.mirc.core.irc.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.network.selector.SelectorManager
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object IrcModule {

    @Provides
    @Singleton
    fun provideSelectorManager(): SelectorManager = SelectorManager(Dispatchers.IO)
}
