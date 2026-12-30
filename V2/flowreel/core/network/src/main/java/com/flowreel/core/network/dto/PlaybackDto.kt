package com.flowreel.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class PlaybackSourceDto(
    val streamUrl: String,
    val drmLicenseUrl: String? = null,
    val mimeType: String,
    val availableQualities: List<String>,
    val captionTracks: List<CaptionTrackDto> = emptyList(),
)

@Serializable
data class CaptionTrackDto(
    val languageCode: String,
    val label: String,
    val url: String,
)
