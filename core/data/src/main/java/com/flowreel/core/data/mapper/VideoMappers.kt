package com.flowreel.core.data.mapper

import com.flowreel.core.database.entity.VideoEntity
import com.flowreel.core.model.CaptionTrack
import com.flowreel.core.model.MediaProviderType
import com.flowreel.core.model.PlaybackCapabilities
import com.flowreel.core.model.PlaybackSource
import com.flowreel.core.model.Video
import com.flowreel.core.model.VideoCategory
import com.flowreel.core.model.VideoProgress
import com.flowreel.core.model.VideoQuality
import com.flowreel.core.network.dto.PlaybackSourceDto
import com.flowreel.core.network.dto.VideoDto
import kotlin.time.Duration.Companion.milliseconds

fun VideoDto.toEntity(fetchedAt: Long): VideoEntity = VideoEntity(
    id = id,
    title = title,
    description = description,
    thumbnailUrl = thumbnailUrl,
    durationMillis = durationMillis,
    creatorId = creatorId,
    creatorName = creatorName,
    creatorAvatarUrl = creatorAvatarUrl,
    viewCount = viewCount,
    likeCount = likeCount,
    publishedAt = publishedAt,
    category = category,
    providerType = providerType,
    isSaved = isSaved,
    isLiked = isLiked,
    streamOnly = capabilities.streamOnly,
    backgroundPlaybackAllowed = capabilities.backgroundPlaybackAllowed,
    pipAllowed = capabilities.pipAllowed,
    offlineAllowed = capabilities.offlineAllowed,
    downloadToDeviceAllowed = capabilities.downloadToDeviceAllowed,
    captionsAvailable = capabilities.captionsAvailable,
    adsEnabled = capabilities.adsEnabled,
    availableQualitiesCsv = capabilities.availableQualities.joinToString(","),
    fetchedAt = fetchedAt,
)

fun VideoEntity.toDomain(progress: VideoProgress? = null): Video = Video(
    id = id,
    title = title,
    description = description,
    thumbnailUrl = thumbnailUrl,
    duration = durationMillis.milliseconds,
    creatorId = creatorId,
    creatorName = creatorName,
    creatorAvatarUrl = creatorAvatarUrl,
    viewCount = viewCount,
    likeCount = likeCount,
    publishedAt = publishedAt,
    category = runCatching { VideoCategory.valueOf(category) }.getOrDefault(VideoCategory.OTHER),
    providerType = runCatching { MediaProviderType.valueOf(providerType) }.getOrDefault(MediaProviderType.FIRST_PARTY),
    progress = progress,
    isSaved = isSaved,
    isLiked = isLiked,
    capabilities = PlaybackCapabilities(
        streamOnly = streamOnly,
        backgroundPlaybackAllowed = backgroundPlaybackAllowed,
        pipAllowed = pipAllowed,
        offlineAllowed = offlineAllowed,
        downloadToDeviceAllowed = downloadToDeviceAllowed,
        captionsAvailable = captionsAvailable,
        availableQualities = availableQualitiesCsv.takeIf { it.isNotBlank() }
            ?.split(",")
            ?.mapNotNull { q -> runCatching { VideoQuality.valueOf(q) }.getOrNull() }
            ?: emptyList(),
        adsEnabled = adsEnabled,
    ),
)

/**
 * Section 4/23/11 — composes with an already-fetched [Video] rather than
 * standing alone: `PlaybackSourceDto` (the `/playback/{id}` response) only
 * ever carried the stream mechanics (URL, DRM, captions), never display
 * metadata or capability flags — those live on `/videos/{id}`'s response,
 * which [com.flowreel.core.data.repository.VideoRepositoryImpl.getPlaybackSource]
 * already has cached by the time this runs. Phase 4 needs title/creator/
 * artwork (for the media notification) and `backgroundPlaybackAllowed` (for
 * the playback service's own background-continuation decision) on
 * [PlaybackSource] itself — see that model's doc comment.
 */
fun PlaybackSourceDto.toDomain(videoId: String, video: Video): PlaybackSource = PlaybackSource(
    videoId = videoId,
    title = video.title,
    creatorName = video.creatorName,
    artworkUrl = video.thumbnailUrl,
    streamUrl = streamUrl,
    drmLicenseUrl = drmLicenseUrl,
    mimeType = mimeType,
    availableQualities = availableQualities.mapNotNull { q -> runCatching { VideoQuality.valueOf(q) }.getOrNull() },
    captionTracks = captionTracks.map { CaptionTrack(it.languageCode, it.label, it.url) },
    backgroundPlaybackAllowed = video.capabilities.backgroundPlaybackAllowed,
    pipAllowed = video.capabilities.pipAllowed,
)
