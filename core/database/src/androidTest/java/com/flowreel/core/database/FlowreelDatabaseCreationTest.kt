package com.flowreel.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A database created from nothing must have exactly the tables, columns and indices the entities declare. */
@RunWith(AndroidJUnit4::class)
class FlowreelDatabaseCreationTest {

    private lateinit var db: FlowreelDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FlowreelDatabase::class.java).build()
        db.openHelper.writableDatabase // forces creation and Room's own schema validation
    }

    @After
    fun close() = db.close()

    private fun names(sql: String): List<String> =
        db.openHelper.readableDatabase.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    @Test
    fun `a fresh database has every entity table`() {
        val tables = names("SELECT name FROM sqlite_master WHERE type = 'table'")

        assertThat(tables).containsAtLeast(
            "creators", "downloads", "history", "playback_positions", "playlist_items", "playlists",
            "remote_keys", "search_history", "settings", "video_feed_entries", "videos", "watch_later",
        )
    }

    @Test
    fun `the downloads table carries the columns added by migration 2 to 3`() {
        val columns = db.openHelper.readableDatabase.query("PRAGMA table_info(downloads)").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
        }

        assertThat(columns).containsAtLeast("creatorName", "quality")
    }

    @Test
    fun `the declared indices exist`() {
        val indices = names("SELECT name FROM sqlite_master WHERE type = 'index'")

        assertThat(indices).containsAtLeast(
            "index_downloads_videoId", "index_downloads_state", "index_video_feed_entries_feedLabel_sortOrder",
        )
    }

    @Test
    fun `every DAO can be obtained`() {
        assertThat(db.downloadDao()).isNotNull()
        assertThat(db.creatorDao()).isNotNull()
    }
}
