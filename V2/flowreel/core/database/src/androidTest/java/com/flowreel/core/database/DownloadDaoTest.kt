package com.flowreel.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.flowreel.core.database.dao.DownloadDao
import com.flowreel.core.database.entity.DownloadEntity
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadDaoTest {

    private lateinit var db: FlowreelDatabase
    private lateinit var dao: DownloadDao

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FlowreelDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.downloadDao()
    }

    @After
    fun close() = db.close()

    private fun download(id: String, state: String, bytes: Long) = DownloadEntity(
        id = id, videoId = id, title = "t", creatorName = "c", thumbnailUrl = "", quality = "Q720P",
        state = state, bytesDownloaded = bytes, totalBytes = 1_000, localFileUri = null,
        mimeType = "video/mp4", createdAt = 0, expiresAt = null, checksum = null,
    )

    @Test
    fun storageUsedCountsEverythingExceptCanceled() = runBlocking {
        dao.upsert(download("1", "COMPLETED", 100))
        dao.upsert(download("2", "DOWNLOADING", 50)) // partial bytes are on disk too
        dao.upsert(download("3", "CANCELED", 999)) // its file was deleted

        assertThat(dao.observeTotalStorageUsed().first()).isEqualTo(150L)
    }

    @Test
    fun storageUsedIsZeroWhenThereAreNoDownloads() = runBlocking {
        assertThat(dao.observeTotalStorageUsed().first()).isEqualTo(0L)
    }

    @Test
    fun markCompletedSetsTheStateAndTheFileUri() = runBlocking {
        dao.upsert(download("1", "DOWNLOADING", 10))

        dao.markCompleted("1", "file:///downloads/a.mp4")

        val after = dao.getById("1")
        assertThat(after?.state).isEqualTo("COMPLETED")
        assertThat(after?.localFileUri).isEqualTo("file:///downloads/a.mp4")
    }

    @Test
    fun updateProgressDoesNotTouchTheState() = runBlocking {
        // The worker reports progress constantly; only the repository may write PAUSED/CANCELED.
        dao.upsert(download("1", "PAUSED", 10))

        dao.updateProgress("1", bytesDownloaded = 500, totalBytes = 1_000)

        val after = dao.getById("1")
        assertThat(after?.state).isEqualTo("PAUSED")
        assertThat(after?.bytesDownloaded).isEqualTo(500L)
    }
}
