package com.flowreel.core.data.di

import com.flowreel.core.data.repository.AuthRepository
import com.flowreel.core.data.repository.AuthRepositoryImpl
import com.flowreel.core.data.repository.CommentRepository
import com.flowreel.core.data.repository.CommentRepositoryImpl
import com.flowreel.core.data.repository.CreatorRepository
import com.flowreel.core.data.repository.CreatorRepositoryImpl
import com.flowreel.core.data.repository.DownloadRepository
import com.flowreel.core.data.repository.DownloadRepositoryImpl
import com.flowreel.core.data.repository.HistoryRepository
import com.flowreel.core.data.repository.HistoryRepositoryImpl
import com.flowreel.core.data.repository.PlaylistRepository
import com.flowreel.core.data.repository.PlaylistRepositoryImpl
import com.flowreel.core.data.repository.SearchRepository
import com.flowreel.core.data.repository.SearchRepositoryImpl
import com.flowreel.core.data.repository.SettingsRepository
import com.flowreel.core.data.repository.SettingsRepositoryImpl
import com.flowreel.core.data.repository.VideoRepository
import com.flowreel.core.data.repository.VideoRepositoryImpl
import com.flowreel.core.data.repository.WatchLaterRepository
import com.flowreel.core.data.repository.WatchLaterRepositoryImpl
import com.flowreel.core.data.session.AuthTokenStore
import com.flowreel.core.network.auth.AuthTokenProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Every repository interface now has a real implementation and binding:
 * `CreatorRepository` and `CommentRepository` arrived in Phase 6b, the last
 * of the contracts Phase 1 declared ahead of time (Section 74-G).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindVideoRepository(impl: VideoRepositoryImpl): VideoRepository

    @Binds
    @Singleton
    abstract fun bindSearchRepository(impl: SearchRepositoryImpl): SearchRepository

    @Binds
    @Singleton
    abstract fun bindHistoryRepository(impl: HistoryRepositoryImpl): HistoryRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: AuthRepositoryImpl): AuthRepository

    @Binds
    @Singleton
    abstract fun bindAuthTokenProvider(impl: AuthTokenStore): AuthTokenProvider

    @Binds
    @Singleton
    abstract fun bindWatchLaterRepository(impl: WatchLaterRepositoryImpl): WatchLaterRepository

    @Binds
    @Singleton
    abstract fun bindPlaylistRepository(impl: PlaylistRepositoryImpl): PlaylistRepository

    @Binds
    @Singleton
    abstract fun bindDownloadRepository(impl: DownloadRepositoryImpl): DownloadRepository

    @Binds
    @Singleton
    abstract fun bindCreatorRepository(impl: CreatorRepositoryImpl): CreatorRepository

    @Binds
    @Singleton
    abstract fun bindCommentRepository(impl: CommentRepositoryImpl): CommentRepository
}
