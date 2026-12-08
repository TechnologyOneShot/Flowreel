package com.flowreel.core.data.repository

import android.content.Context
import android.webkit.MimeTypeMap
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.data.mapper.toDomain
import com.flowreel.core.data.util.toDomainError
import com.flowreel.core.database.dao.DownloadDao
import com.flowreel.core.database.dao.VideoDao
import com.flowreel.core.database.entity.DownloadEntity
import com.flowreel.core.download.DownloadFiles
import com.flowreel.core.download.DownloadWorker
import com.flowreel.core.download.FilenameSanitizer
import com.flowreel.core.model.DownloadItem
import com.flowreel.core.model.DownloadState
import com.flowreel.core.model.error.DomainError
import com.flowreel.core.network.api.FlowreelApiService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Section 54 — every write here traces back to a real backend authorization
 * response. [requestDownload] is the only way a row in `downloads` gets
 * created, and it always calls `GET /downloads/{id}/authorization` first;
 * [DownloadState.QUEUED] is never set from a client-side guess at
 * eligibility. [DownloadWorker] does the actual byte transfer — this class
 * only ever enqueues/cancels that work and keeps Room in sync with it.
 *
 * A download's `id` is its `videoId`: one download per video, which makes
 * Section 14's duplicate prevention structural rather than a check someone
 * could forget, and keeps the on-disk filename (derived from title/creator,
 * never the server's raw filename) stable across pause/resume.
 */
@Singleton
class DownloadRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: FlowreelApiService,
    private val downloadDao: DownloadDao,
    private val videoDao: VideoDao,
    private val workManager: WorkManager,
    private val settingsRepository: SettingsRepository,
    private val dispatchers: DispatcherProvider,
) : DownloadRepository {

    override fun observeDownloads(): Flow<List<DownloadItem>> =
        downloadDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeTotalStorageUsedBytes(): Flow<Long> = downloadDao.observeTotalStorageUsed()

    override suspend fun requestDownload(videoId: String): DataResult<DownloadItem> = withContext(dispatchers.io) {
        val existing = downloadDao.getById(videoId)
        // Section 14 — duplicate prevention: an in-progress or already
        // completed download is returned as-is, not re-authorized/re-enqueued.
        if (existing != null && existing.state in ACTIVE_OR_DONE_STATES) {
            return@withContext DataResult.Success(existing.toDomain())
        }

        runCatching {
            val authorization = api.getDownloadAuthorization(videoId)
            // A local copy, not smart-casting the property: DownloadAuthorizationDto
            // lives in :core:network, and Kotlin won't smart-cast a public
            // property declared in a different module.
            val signedUrl = authorization.signedDownloadUrl
            if (!authorization.downloadAllowed || signedUrl == null) {
                throw DownloadNotAuthorizedException(authorization.denialReason)
            }

            val video = videoDao.getById(videoId)
                ?: throw IllegalStateException("Video must be cached before it can be downloaded")

            // An EXPIRED file is stale by definition; start over rather than
            // asking for a byte range past the end of a finished file.
            if (existing != null && existing.state == DownloadState.EXPIRED.name) deleteLocalFile(existing)

            val entity = DownloadEntity(
                id = videoId,
                videoId = videoId,
                title = video.title,
                creatorName = video.creatorName,
                thumbnailUrl = video.thumbnailUrl,
                quality = authorization.maxQuality ?: "AUTO",
                state = DownloadState.QUEUED.name,
                bytesDownloaded = 0L,
                totalBytes = 0L,
                localFileUri = null,
                mimeType = authorization.mimeType ?: "video/mp4",
                createdAt = System.currentTimeMillis(),
                expiresAt = authorization.expiresAt,
                checksum = authorization.checksum,
            )
            downloadDao.upsert(entity)

            enqueueWorker(videoId, signedUrl, fileNameFor(entity), authorization.checksum)
            entity.toDomain()
        }.fold(
            onSuccess = { DataResult.Success(it) },
            onFailure = { DataResult.Error(it.toDownloadError()) },
        )
    }

    override suspend fun pause(downloadId: String): DataResult<Unit> = withContext(dispatchers.io) {
        runCatching {
            // A download can finish, fail or be stopped between the tap and this call; writing PAUSED then would
            // overwrite COMPLETED. Only a queued or running download can be paused.
            val existing = downloadDao.getById(downloadId) ?: throw IllegalStateException("No such download")
            if (existing.state == DownloadState.QUEUED.name || existing.state == DownloadState.DOWNLOADING.name) {
                workManager.cancelUniqueWork(workName(downloadId))
                // The one writer of PAUSED (it reflects user intent) — the worker
                // deliberately never writes it; see DownloadWorker.
                downloadDao.updateState(downloadId, DownloadState.PAUSED.name)
            }
        }.fold(
            onSuccess = { DataResult.Success(Unit) },
            onFailure = { DataResult.Error(it.toDownloadError()) },
        )
    }

    /** Also what "Retry" calls (FAILED / EXPIRED): always re-authorizes, since the old signed URL is short-lived (Section 54). */
    override suspend fun resume(downloadId: String): DataResult<Unit> = withContext(dispatchers.io) {
        runCatching {
            val existing = downloadDao.getById(downloadId) ?: throw IllegalStateException("No such download")

            val authorization = api.getDownloadAuthorization(existing.videoId)
            val signedUrl = authorization.signedDownloadUrl
            if (!authorization.downloadAllowed || signedUrl == null) {
                // Revoked since it started (Section 54: "downloads should be revocable").
                downloadDao.updateState(downloadId, DownloadState.FAILED.name)
                throw DownloadNotAuthorizedException(authorization.denialReason)
            }

            val startFresh = existing.state == DownloadState.EXPIRED.name
            if (startFresh) deleteLocalFile(existing)

            val refreshed = existing.copy(
                state = DownloadState.QUEUED.name,
                quality = authorization.maxQuality ?: existing.quality,
                expiresAt = authorization.expiresAt,
                checksum = authorization.checksum ?: existing.checksum,
                bytesDownloaded = if (startFresh) 0L else existing.bytesDownloaded,
                totalBytes = if (startFresh) 0L else existing.totalBytes,
                localFileUri = if (startFresh) null else existing.localFileUri,
            )
            downloadDao.upsert(refreshed)
            enqueueWorker(downloadId, signedUrl, fileNameFor(refreshed), refreshed.checksum)
        }.fold(
            onSuccess = { DataResult.Success(Unit) },
            onFailure = { DataResult.Error(it.toDownloadError()) },
        )
    }

    override suspend fun cancel(downloadId: String): DataResult<Unit> = withContext(dispatchers.io) {
        runCatching {
            workManager.cancelUniqueWork(workName(downloadId))
            downloadDao.getById(downloadId)?.let { deleteLocalFile(it) }
            downloadDao.updateState(downloadId, DownloadState.CANCELED.name)
        }.fold(
            onSuccess = { DataResult.Success(Unit) },
            onFailure = { DataResult.Error(it.toDownloadError()) },
        )
    }

    override suspend fun delete(downloadId: String): DataResult<Unit> = withContext(dispatchers.io) {
        runCatching {
            workManager.cancelUniqueWork(workName(downloadId))
            downloadDao.getById(downloadId)?.let { deleteLocalFile(it) }
            downloadDao.delete(downloadId)
        }.fold(
            onSuccess = { DataResult.Success(Unit) },
            onFailure = { DataResult.Error(it.toDownloadError()) },
        )
    }

    override suspend fun getUsableLocalDownload(videoId: String): DownloadItem? = withContext(dispatchers.io) {
        val entity = downloadDao.getByVideoId(videoId) ?: return@withContext null
        if (entity.state != DownloadState.COMPLETED.name) return@withContext null

        val expiresAt = entity.expiresAt
        if (expiresAt != null && expiresAt <= System.currentTimeMillis()) {
            // Section 14 — lazy expiration: discovered the moment it's
            // actually needed rather than via a background sweep.
            downloadDao.updateState(entity.id, DownloadState.EXPIRED.name)
            return@withContext null
        }

        // Section 14 — corrupted/missing-file detection: a completed row
        // whose file is gone (user cleared app storage, etc.) isn't playable.
        val file = DownloadFiles.file(context, fileNameFor(entity))
        if (!file.exists() || file.length() == 0L) {
            downloadDao.updateState(entity.id, DownloadState.FAILED.name)
            return@withContext null
        }

        entity.toDomain()
    }

    private suspend fun enqueueWorker(downloadId: String, signedUrl: String, fileName: String, checksum: String?) {
        val wifiOnly = settingsRepository.observeWifiOnlyDownloads().first()
        val notify = settingsRepository.observeDownloadNotificationsEnabled().first()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraints)
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_DOWNLOAD_ID to downloadId,
                    DownloadWorker.KEY_SIGNED_URL to signedUrl,
                    DownloadWorker.KEY_FILE_NAME to fileName,
                    DownloadWorker.KEY_CHECKSUM to checksum,
                    DownloadWorker.KEY_NOTIFY to notify,
                ),
            )
            .build()

        workManager.enqueueUniqueWork(workName(downloadId), ExistingWorkPolicy.REPLACE, request)
    }

    /** Section 14 — safe, deterministic, never the server's raw filename. The worker and every cleanup path derive the same name from this. */
    private fun fileNameFor(entity: DownloadEntity): String {
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(entity.mimeType) ?: "mp4"
        return FilenameSanitizer.buildSafeFileName(entity.creatorName, entity.title, extension)
    }

    private fun deleteLocalFile(entity: DownloadEntity) {
        runCatching { DownloadFiles.file(context, fileNameFor(entity)).delete() }
    }

    private fun Throwable.toDownloadError(): DomainError =
        if (this is DownloadNotAuthorizedException) {
            DomainError.Permission(message ?: "Download is not allowed for this video.")
        } else {
            toDomainError()
        }

    private fun workName(downloadId: String) = "download_$downloadId"

    private class DownloadNotAuthorizedException(reason: String?) :
        Exception(reason ?: "Download is not allowed for this video.")

    companion object {
        private val ACTIVE_OR_DONE_STATES = setOf(
            DownloadState.QUEUED.name,
            DownloadState.DOWNLOADING.name,
            DownloadState.COMPLETED.name,
        )
    }
}
