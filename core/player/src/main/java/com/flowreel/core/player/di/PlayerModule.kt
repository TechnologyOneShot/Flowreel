package com.flowreel.core.player.di

import com.flowreel.core.player.MediaControllerPlaybackManager
import com.flowreel.core.player.PlaybackManager
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PlayerModule {
    @Binds
    @Singleton
    abstract fun bindPlaybackManager(impl: MediaControllerPlaybackManager): PlaybackManager
}
