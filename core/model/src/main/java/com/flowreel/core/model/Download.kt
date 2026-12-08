package com.flowreel.core.model

/**
 * A user-initiated offline download. The *authorization* to create one
 * always comes from the backend (Section 54) — this model represents the
 * local record of an authorized, in-progress-or-completed transfer, never a
 * client-side assertion of eligibility.
 */
data class DownloadItem(
    val id: String,
    val videoId: String,
    val title: String,
    val creatorName: String,
    val thumbnailUrl: String,
    val quality: String,
    val state: DownloadState,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val localFileUri: String?,
    val mimeType: String,
    val createdAt: Long,
    val expiresAt: Long?,
    val checksum: String?,
)

enum class DownloadState {
    QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, EXPIRED, CANCELED
}
