package com.flowreel.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.flowreel.core.database.entity.DownloadEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :downloadId")
    fun observe(downloadId: String): Flow<DownloadEntity?>

    @Query("SELECT * FROM downloads WHERE id = :downloadId")
    suspend fun getById(downloadId: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE videoId = :videoId LIMIT 1")
    suspend fun getByVideoId(videoId: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(download: DownloadEntity)

    @Query("UPDATE downloads SET state = :state WHERE id = :downloadId")
    suspend fun updateState(downloadId: String, state: String)

    @Query("UPDATE downloads SET bytesDownloaded = :bytesDownloaded, totalBytes = :totalBytes WHERE id = :downloadId")
    suspend fun updateProgress(downloadId: String, bytesDownloaded: Long, totalBytes: Long)

    @Query("UPDATE downloads SET state = 'COMPLETED', localFileUri = :localFileUri WHERE id = :downloadId")
    suspend fun markCompleted(downloadId: String, localFileUri: String)

    @Query("DELETE FROM downloads WHERE id = :downloadId")
    suspend fun delete(downloadId: String)

    // Section 30 — "overall storage used": everything with bytes actually on
    // disk. Partial (downloading/paused/failed-and-retryable) files count;
    // only CANCELED doesn't, because cancel() deletes its file.
    @Query("SELECT COALESCE(SUM(bytesDownloaded), 0) FROM downloads WHERE state != 'CANCELED'")
    fun observeTotalStorageUsed(): Flow<Long>
}
