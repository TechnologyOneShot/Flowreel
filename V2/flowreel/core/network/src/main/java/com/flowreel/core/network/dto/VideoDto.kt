package com.flowreel.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class VideoDto(
    val id: String,
    val title: String,
    val description: String,
    val thumbnailUrl: String,
    val durationMillis: Long,
    val creatorId: String,
    val creatorName: String,
    val creatorAvatarUrl: String,
    val viewCount: Long,
    val likeCount: Long,
    val publishedAt: Long,
    val category: String,
    val providerType: String,
    val isSaved: Boolean = false,
    val isLiked: Boolean = false,
    val capabilities: PlaybackCapabilitiesDto,
)

@Serializable
data class PlaybackCapabilitiesDto(
    val streamOnly: Boolean,
    val backgroundPlaybackAllowed: Boolean,
    val pipAllowed: Boolean,
    val offlineAllowed: Boolean,
    val downloadToDeviceAllowed: Boolean,
    val captionsAvailable: Boolean,
    val availableQualities: List<String>,
    val adsEnabled: Boolean,
)
