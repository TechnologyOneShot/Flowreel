package com.flowreel.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import com.flowreel.core.database.converter.Converters
import com.flowreel.core.database.dao.CreatorDao
import com.flowreel.core.database.dao.DownloadDao
import com.flowreel.core.database.dao.FeedDao
import com.flowreel.core.database.dao.HistoryDao
import com.flowreel.core.database.dao.PlaybackPositionDao
import com.flowreel.core.database.dao.PlaylistDao
import com.flowreel.core.database.dao.RemoteKeyDao
import com.flowreel.core.database.dao.SearchHistoryDao
import com.flowreel.core.database.dao.SettingsDao
import com.flowreel.core.database.dao.VideoDao
import com.flowreel.core.database.dao.WatchLaterDao
import com.flowreel.core.database.entity.CreatorEntity
import com.flowreel.core.database.entity.DownloadEntity
import com.flowreel.core.database.entity.HistoryEntity
import com.flowreel.core.database.entity.PlaybackPositionEntity
import com.flowreel.core.database.entity.PlaylistEntity
import com.flowreel.core.database.entity.PlaylistItemEntity
import com.flowreel.core.database.entity.RemoteKeyEntity
import com.flowreel.core.database.entity.SearchHistoryEntity
import com.flowreel.core.database.entity.SettingsEntity
import com.flowreel.core.database.entity.VideoEntity
import com.flowreel.core.database.entity.VideoFeedEntryEntity
import com.flowreel.core.database.entity.WatchLaterEntity
import com.flowreel.core.database.migration.MIGRATION_1_2
import com.flowreel.core.database.migration.MIGRATION_2_3

@Database(
    entities = [
        VideoEntity::class,
        CreatorEntity::class,
        HistoryEntity::class,
        WatchLaterEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        DownloadEntity::class,
        SearchHistoryEntity::class,
        PlaybackPositionEntity::class,
        SettingsEntity::class,
        RemoteKeyEntity::class,
        VideoFeedEntryEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class FlowreelDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao
    abstract fun creatorDao(): CreatorDao
    abstract fun historyDao(): HistoryDao
    abstract fun watchLaterDao(): WatchLaterDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun downloadDao(): DownloadDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun playbackPositionDao(): PlaybackPositionDao
    abstract fun settingsDao(): SettingsDao
    abstract fun feedDao(): FeedDao
    abstract fun remoteKeyDao(): RemoteKeyDao

    companion object {
        const val DATABASE_NAME = "flowreel.db"

        /**
         * Section 20 — migrations, never destructive recreation.
         * `fallbackToDestructiveMigration()` is never called in this
         * project — a missing migration should fail loudly in CI, not
         * silently wipe a user's history and downloads.
         */
        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
    }
}
