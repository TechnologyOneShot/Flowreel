package com.flowreel.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Section 20 — a real migration, not a destructive fallback. Adds the two
 * tables Phase 2's Paging 3 RemoteMediator needs; every other Phase 1 table
 * is untouched, so no existing history/downloads/settings data is lost.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `remote_keys` (
                `label` TEXT NOT NULL,
                `nextPageToken` TEXT,
                PRIMARY KEY(`label`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `video_feed_entries` (
                `feedLabel` TEXT NOT NULL,
                `videoId` TEXT NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                PRIMARY KEY(`feedLabel`, `videoId`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_video_feed_entries_feedLabel_sortOrder` " +
                "ON `video_feed_entries` (`feedLabel`, `sortOrder`)",
        )
    }
}

/**
 * Section 30 (Phase 5) — the downloads list needs to show the creator name
 * and the downloaded quality tier, neither of which Phase 1's original
 * `downloads` table had. `NOT NULL DEFAULT ''`/`'AUTO'` keeps any existing
 * rows valid without a destructive table rebuild.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `downloads` ADD COLUMN `creatorName` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `downloads` ADD COLUMN `quality` TEXT NOT NULL DEFAULT 'AUTO'")
    }
}
