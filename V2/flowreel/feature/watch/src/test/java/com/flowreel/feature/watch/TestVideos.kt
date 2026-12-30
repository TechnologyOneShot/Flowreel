package com.flowreel.feature.watch

import com.flowreel.core.model.MediaProviderType
import com.flowreel.core.model.PlaybackCapabilities
import com.flowreel.core.model.Video
import com.flowreel.core.model.VideoCategory
import kotlin.time.Duration.Companion.seconds

internal fun testVideo(id: String = "v1") = Video(
    id = id, title = "t", description = "d", thumbnailUrl = "", duration = 60.seconds,
    creatorId = "c", creatorName = "n", creatorAvatarUrl = "", viewCount = 0, likeCount = 0, publishedAt = 0,
    category = VideoCategory.OTHER, providerType = MediaProviderType.FIRST_PARTY, progress = null,
    isSaved = false, isLiked = false,
    capabilities = PlaybackCapabilities(
        streamOnly = false, backgroundPlaybackAllowed = false, pipAllowed = true, offlineAllowed = false,
        downloadToDeviceAllowed = false, captionsAvailable = false, availableQualities = emptyList(), adsEnabled = false,
    ),
)
