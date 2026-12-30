package com.flowreel.core.data.mapper

import com.flowreel.core.database.entity.DownloadEntity
import com.flowreel.core.model.DownloadItem
import com.flowreel.core.model.DownloadState
import com.flowreel.core.model.PlaybackSource
import com.flowreel.core.model.Video

/**
 * Section 67 — offline playback: builds a [PlaybackSource] that points at
 * the local file instead of fetching a stream URL from the network.
 * [PlaybackSource.drmLicenseUrl] is always `null` here — downloads in this
 * phase don't support DRM-protected content; ExoPlayer's offline DRM license
 * storage (`OfflineLicenseHelper`) is real additional work this phase
 * doesn't include, and the backend is expected to only set
 * `downloadToDeviceAllowed = true` for content that doesn't need it. See
 * DOWNLOADS.md.
 */
fun DownloadItem.toPlaybackSource(video: Video): PlaybackSource = PlaybackSource(
    videoId = videoId,
    title = video.title,
    creatorName = video.creatorName,
    artworkUrl = video.thumbnailUrl,
    streamUrl = requireNotNull(localFileUri) { "toPlaybackSource requires a completed download with a local file" },
    drmLicenseUrl = null,
    mimeType = mimeType,
    availableQualities = emptyList(),
    captionTracks = emptyList(),
    backgroundPlaybackAllowed = video.capabilities.backgroundPlaybackAllowed,
    pipAllowed = video.capabilities.pipAllowed,
)

fun DownloadEntity.toDomain(): DownloadItem = DownloadItem(
    id = id,
    videoId = videoId,
    title = title,
    creatorName = creatorName,
    thumbnailUrl = thumbnailUrl,
    quality = quality,
    state = runCatching { DownloadState.valueOf(state) }.getOrDefault(DownloadState.FAILED),
    bytesDownloaded = bytesDownloaded,
    totalBytes = totalBytes,
    localFileUri = localFileUri,
    mimeType = mimeType,
    createdAt = createdAt,
    expiresAt = expiresAt,
    checksum = checksum,
)
