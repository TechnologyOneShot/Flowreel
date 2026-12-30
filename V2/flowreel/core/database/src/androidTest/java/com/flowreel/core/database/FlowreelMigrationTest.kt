package com.flowreel.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.flowreel.core.database.migration.MIGRATION_1_2
import com.flowreel.core.database.migration.MIGRATION_2_3
import com.google.common.truth.Truth.assertThat
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real migrations on a real SQLite, validated by Room against the EXPORTED schema JSON.
 *
 * Those JSON files are written only by the real Room processor during a build, and they are committed under
 * core/database/schemas/ (see TESTING.md). A schema version whose JSON is not there yet makes its test report
 * SKIPPED — an assumption failure, which is not a pass and is never counted as one.
 *
 * The version-1 and version-2 shapes of `downloads` used below are the current entity minus the two columns
 * migration 2->3 adds (`creatorName`, `quality`); migration 1->2 only creates `remote_keys` and
 * `video_feed_entries`. Check them against 1.json / 2.json when those exist.
 */
@RunWith(AndroidJUnit4::class)
class FlowreelMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), FlowreelDatabase::class.java)

    private val name = "flowreel-migration-test"

    private fun requireSchema(vararg versions: Int) {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        for (v in versions) {
            val present = runCatching { assets.open("${FlowreelDatabase::class.java.name}/$v.json").close() }.isSuccess
            assumeTrue("schema JSON for version $v is not committed yet (see TESTING.md)", present)
        }
    }

    private val insertOldDownload = """
        INSERT INTO downloads (id, videoId, title, thumbnailUrl, state, bytesDownloaded, totalBytes, localFileUri, mimeType, createdAt, expiresAt, checksum)
        VALUES ('d1', 'v1', 'A title', '', 'COMPLETED', 500, 1000, NULL, 'video/mp4', 123, NULL, NULL)
    """.trimIndent()

    private fun androidx.sqlite.db.SupportSQLiteDatabase.tableNames(): List<String> =
        query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    @Test
    fun migrate2To3_keepsExistingRowsAndAddsTheTwoColumnsWithTheirDefaults() {
        requireSchema(2, 3)
        helper.createDatabase(name, 2).apply { execSQL(insertOldDownload); close() }

        val db = helper.runMigrationsAndValidate(name, 3, true, MIGRATION_2_3)

        db.query("SELECT id, creatorName, quality, state, bytesDownloaded, totalBytes FROM downloads").use { c ->
            assertThat(c.count).isEqualTo(1)
            c.moveToFirst()
            assertThat(c.getString(0)).isEqualTo("d1")
            assertThat(c.getString(1)).isEqualTo("")          // DEFAULT ''
            assertThat(c.getString(2)).isEqualTo("AUTO")      // DEFAULT 'AUTO'
            assertThat(c.getString(3)).isEqualTo("COMPLETED") // existing data intact
            assertThat(c.getLong(4)).isEqualTo(500L)
            assertThat(c.getLong(5)).isEqualTo(1000L)
        }
    }

    @Test
    fun migrate1To2_createsTheFeedTablesAndKeepsExistingRows() {
        requireSchema(1, 2)
        helper.createDatabase(name, 1).apply { execSQL(insertOldDownload); close() }

        val db = helper.runMigrationsAndValidate(name, 2, true, MIGRATION_1_2)

        assertThat(db.tableNames()).containsAtLeast("remote_keys", "video_feed_entries")
        db.query("SELECT COUNT(*) FROM downloads").use { c -> c.moveToFirst(); assertThat(c.getInt(0)).isEqualTo(1) }
        db.query("SELECT COUNT(*) FROM video_feed_entries").use { c -> c.moveToFirst(); assertThat(c.getInt(0)).isEqualTo(0) }
    }

    @Test
    fun migrate1To3_directly_runsBothMigrationsInOrder() {
        requireSchema(1, 3)
        helper.createDatabase(name, 1).apply { execSQL(insertOldDownload); close() }

        val db = helper.runMigrationsAndValidate(name, 3, true, MIGRATION_1_2, MIGRATION_2_3)

        assertThat(db.tableNames()).containsAtLeast("remote_keys", "video_feed_entries")
        db.query("SELECT quality FROM downloads WHERE id = 'd1'").use { c -> c.moveToFirst(); assertThat(c.getString(0)).isEqualTo("AUTO") }
    }

    @Test
    fun theMigrationListPassedToRoomCoversEveryStep() {
        // No schema files needed: guards against a version bump that forgets its migration in FlowreelDatabase.
        assertThat(FlowreelDatabase.MIGRATIONS.map { it.startVersion to it.endVersion })
            .containsExactly(1 to 2, 2 to 3).inOrder()
    }
}
