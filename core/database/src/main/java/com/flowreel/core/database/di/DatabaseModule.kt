package com.flowreel.core.database.di

import android.content.Context
import androidx.room.Room
import com.flowreel.core.database.FlowreelDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): FlowreelDatabase =
        Room.databaseBuilder(context, FlowreelDatabase::class.java, FlowreelDatabase.DATABASE_NAME)
            .apply { FlowreelDatabase.MIGRATIONS.forEach { addMigrations(it) } }
            .build()

    @Provides
    fun provideVideoDao(db: FlowreelDatabase) = db.videoDao()

    @Provides
    fun provideCreatorDao(db: FlowreelDatabase) = db.creatorDao()

    @Provides
    fun provideHistoryDao(db: FlowreelDatabase) = db.historyDao()

    @Provides
    fun provideWatchLaterDao(db: FlowreelDatabase) = db.watchLaterDao()

    @Provides
    fun providePlaylistDao(db: FlowreelDatabase) = db.playlistDao()

    @Provides
    fun provideDownloadDao(db: FlowreelDatabase) = db.downloadDao()

    @Provides
    fun provideSearchHistoryDao(db: FlowreelDatabase) = db.searchHistoryDao()

    @Provides
    fun providePlaybackPositionDao(db: FlowreelDatabase) = db.playbackPositionDao()

    @Provides
    fun provideSettingsDao(db: FlowreelDatabase) = db.settingsDao()

    @Provides
    fun provideFeedDao(db: FlowreelDatabase) = db.feedDao()

    @Provides
    fun provideRemoteKeyDao(db: FlowreelDatabase) = db.remoteKeyDao()
}
