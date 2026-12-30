package com.flowreel.core.data.repository

import com.flowreel.core.common.result.DataResult
import com.flowreel.core.model.DownloadItem
import kotlinx.coroutines.flow.Flow

/**
 * [requestDownload] is intentionally the ONLY entry point into downloading:
 * it always goes through backend authorization first (Section 54) — there
 * is no method here that starts a transfer from a client-supplied URL.
 */
interface DownloadRepository {
    fun observeDownloads(): Flow<List<DownloadItem>>
    fun observeTotalStorageUsedBytes(): Flow<Long>
    suspend fun requestDownload(videoId: String): DataResult<DownloadItem>
    suspend fun pause(downloadId: String): DataResult<Unit>
    suspend fun resume(downloadId: String): DataResult<Unit>
    suspend fun cancel(downloadId: String): DataResult<Unit>
    suspend fun delete(downloadId: String): DataResult<Unit>

    /** Section 67 — a completed, not-yet-expired local copy of this video, if one exists. Used by WatchViewModel to prefer offline playback over a fresh network fetch. */
    suspend fun getUsableLocalDownload(videoId: String): DownloadItem?
}
