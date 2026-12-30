package com.flowreel.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class PlaylistDto(
    val id: String,
    val title: String,
    val description: String = "",
    val thumbnailUrl: String,
    val itemCount: Int,
    val ownerId: String,
)

@Serializable
data class CreatePlaylistRequestDto(val title: String, val description: String = "")

@Serializable
data class AddPlaylistItemRequestDto(val videoId: String)
