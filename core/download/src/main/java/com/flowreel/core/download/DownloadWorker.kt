package com.flowreel.core.download

import android.content.Context
import android.os.SystemClock
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.flowreel.core.common.analytics.Analytics
import com.flowreel.core.common.analytics.AnalyticsEvent
import com.flowreel.core.database.dao.DownloadDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Section 14/54 — the only place bytes actually move from a backend-issued
 * signed URL to local storage. It trusts nothing it wasn't explicitly handed
 * as input data by DownloadRepositoryImpl, which itself only ever got that
 * data from a real `/downloads/{id}/authorization` response — this worker
 * has no way to start a transfer from an arbitrary client-supplied URL.
 *
 * "Pause" (Section 30) is implemented as cancelling this work via
 * WorkManager and keeping whatever bytes already landed on disk; "resume" is
 * a fresh authorization call (the signed URL is short-lived and may have
 * expired) followed by re-enqueuing this worker, which resumes via an HTTP
 * Range request from the existing file's current length — never trusting a
 * passed-in offset, always the file's own actual size.
 *
 * Section 38 (Phase 6b) — when the user has download notifications on, the
 * worker promotes itself to a foreground service with a live progress
 * notification, and posts a completed/failed notification at the end.
 */
@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val downloadDao: DownloadDao,
    @DownloadHttpClient private val httpClient: OkHttpClient,
    private val analytics: Analytics,
) : CoroutineWorker(appContext, workerParams) {

    // Whether Android is letting us show the foreground progress notification.
    // Starting a foreground service from the background is restricted on
    // Android 12+; if a request is refused we stop asking and just download
    // quietly — the transfer itself never depends on the notification.
    private var canShowProgress = false
    private var lastNotificationAt = 0L

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val downloadId = inputData.getString(KEY_DOWNLOAD_ID) ?: return@withContext Result.failure()
        val signedUrl = inputData.getString(KEY_SIGNED_URL) ?: return@withContext Result.failure()
        val fileName = inputData.getString(KEY_FILE_NAME) ?: return@withContext Result.failure()
        val expectedChecksum = inputData.getString(KEY_CHECKSUM)
        val notify = inputData.getBoolean(KEY_NOTIFY, false)
        val title = downloadDao.getById(downloadId)?.title ?: "Download"
        canShowProgress = notify

        val outputDir = DownloadFiles.directory(applicationContext)
        if (!outputDir.exists()) outputDir.mkdirs()
        val outputFile = DownloadFiles.file(applicationContext, fileName)

        // Section 14 — disk-space check before starting or resuming.
        if (outputDir.usableSpace < MIN_FREE_SPACE_BYTES) {
            downloadDao.updateState(downloadId, "FAILED")
            analytics.log(AnalyticsEvent.DownloadFinished(success = false))
            if (notify) DownloadNotifications.notifyFailed(applicationContext, downloadId, title, "not enough free storage")
            return@withContext Result.failure(workDataOf(KEY_ERROR to "Not enough free storage"))
        }

        return@withContext try {
            downloadDao.updateState(downloadId, "DOWNLOADING")
            showProgress(downloadId, title, bytes = 0L, total = 0L)
            val wasStopped = streamToFile(signedUrl, outputFile, downloadId) { bytes, total ->
                showProgress(downloadId, title, bytes, total)
            }

            // Section 30 — a pause. Deliberately NOT written to Room from
            // here: DownloadRepositoryImpl.pause() is the one writer of
            // PAUSED (it reflects user intent). A system-initiated stop,
            // like losing the Wi-Fi-only constraint, isn't a user pause —
            // WorkManager reschedules it and the next run sets DOWNLOADING
            // again — and having two writers for PAUSED raced.
            if (wasStopped) return@withContext Result.success()

            if (expectedChecksum != null) {
                val actualChecksum = computeSha256(outputFile)
                if (!actualChecksum.equals(expectedChecksum, ignoreCase = true)) {
                    // Section 14 — corrupted-file detection: never hand the
                    // player a file that doesn't match what the backend said
                    // it authorized.
                    outputFile.delete()
                    downloadDao.updateState(downloadId, "FAILED")
                    analytics.log(AnalyticsEvent.DownloadFinished(success = false))
                    if (notify) DownloadNotifications.notifyFailed(applicationContext, downloadId, title, "the file didn't pass verification")
                    return@withContext Result.failure(workDataOf(KEY_ERROR to "Checksum verification failed"))
                }
            }

            downloadDao.markCompleted(downloadId, outputFile.toURI().toString())
            analytics.log(AnalyticsEvent.DownloadFinished(success = true))
            if (notify) DownloadNotifications.notifyCompleted(applicationContext, downloadId, title)
            Result.success()
        } catch (e: CancellationException) {
            throw e // Rule 14 — never swallow cancellation.
        } catch (e: Exception) {
            when {
                isStopped -> Result.success() // a stop mid-read surfaces as an IOException; not a failure.
                runAttemptCount + 1 >= MAX_ATTEMPTS -> {
                    // Section 67 — "no endless retry loops": give up visibly.
                    downloadDao.updateState(downloadId, "FAILED")
                    analytics.log(AnalyticsEvent.DownloadFinished(success = false))
                    if (notify) DownloadNotifications.notifyFailed(applicationContext, downloadId, title, "please try again")
                    Result.failure(workDataOf(KEY_ERROR to (e.message ?: "Download failed")))
                }
                else -> {
                    downloadDao.updateState(downloadId, "QUEUED") // waiting for WorkManager's backoff retry
                    Result.retry()
                }
            }
        }
    }

    /** Returns `true` if streaming stopped early because the work itself was stopped (a pause), `false` if it completed normally. */
    private suspend fun streamToFile(
        url: String,
        outputFile: File,
        downloadId: String,
        onProgress: suspend (bytes: Long, total: Long) -> Unit,
    ): Boolean {
        val resumeFromByte = if (outputFile.exists()) outputFile.length() else 0L

        val request = Request.Builder()
            .url(url)
            .apply { if (resumeFromByte > 0) addHeader("Range", "bytes=$resumeFromByte-") }
            .build()

        httpClient.newCall(request).execute().use { response ->
            // 416 Range Not Satisfiable with a non-empty file means the
            // bytes on disk already cover the whole resource (e.g. a pause
            // that landed right at the end). Nothing left to fetch — fall
            // through to checksum verification instead of failing/retrying.
            if (response.code == 416 && resumeFromByte > 0) return false
            if (!response.isSuccessful) throw IOException("Download failed: HTTP ${response.code}")
            val body = response.body ?: throw IOException("Empty response body")
            val isPartial = response.code == 206
            val startOffset = if (isPartial) resumeFromByte else 0L
            val totalBytes = DownloadSizes.expectedTotal(startOffset, body.contentLength())

            RandomAccessFile(outputFile, "rw").use { output ->
                if (isPartial) output.seek(startOffset) else output.setLength(0)
                body.byteStream().use { input ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var bytesTotal = startOffset
                    var lastReportedAt = startOffset

                    while (true) {
                        if (isStopped) break
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        bytesTotal += read

                        // Rule 12/17-style throttling — a DB write every
                        // ~512KB, not on every buffer, so a fast connection
                        // doesn't turn this into a write-per-millisecond loop.
                        if (bytesTotal - lastReportedAt >= PROGRESS_UPDATE_THRESHOLD_BYTES) {
                            downloadDao.updateProgress(downloadId, bytesTotal, totalBytes)
                            onProgress(bytesTotal, totalBytes)
                            lastReportedAt = bytesTotal
                        }
                    }
                    // If the server never said how long the file is, the finished size is what arrived.
                    val finalTotal = DownloadSizes.finalTotal(totalBytes, bytesTotal)
                    downloadDao.updateProgress(downloadId, bytesTotal, finalTotal)
                    onProgress(bytesTotal, finalTotal)
                    // Without a checksum nothing else would notice a stream that ended short of the announced
                    // length; treat it as an ordinary failed attempt so the retry path handles it.
                    if (DownloadSizes.endedEarly(totalBytes, bytesTotal, isStopped)) {
                        throw IOException("Connection closed after $bytesTotal of $totalBytes bytes")
                    }
                }
            }
        }
        return isStopped
    }

    /** Throttled to ~1/second: Android drops notification updates that arrive faster than a handful per second anyway. */
    private suspend fun showProgress(downloadId: String, title: String, bytes: Long, total: Long) {
        if (!canShowProgress) return
        val now = SystemClock.elapsedRealtime()
        if (lastNotificationAt != 0L && now - lastNotificationAt < NOTIFICATION_INTERVAL_MS) return
        lastNotificationAt = now
        try {
            setForeground(DownloadNotifications.foregroundInfo(applicationContext, downloadId, title, bytes, total))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            canShowProgress = false // refused (e.g. background-start restrictions) — carry on without it.
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val KEY_DOWNLOAD_ID = "download_id"
        const val KEY_SIGNED_URL = "signed_url"
        const val KEY_FILE_NAME = "file_name"
        const val KEY_CHECKSUM = "checksum"
        const val KEY_NOTIFY = "notify"
        const val KEY_ERROR = "error"
        private const val BUFFER_SIZE = 8 * 1024
        private const val PROGRESS_UPDATE_THRESHOLD_BYTES = 512 * 1024L
        private const val NOTIFICATION_INTERVAL_MS = 1_000L
        private const val MIN_FREE_SPACE_BYTES = 100L * 1024 * 1024 // 100 MB headroom
        private const val MAX_ATTEMPTS = 5
    }
}
