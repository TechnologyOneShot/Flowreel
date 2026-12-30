package com.flowreel.core.model

data class Playlist(
    val id: String,
    val title: String,
    val description: String,
    val thumbnailUrl: String,
    val itemCount: Int,
    val ownerId: String,
)

data class PlaylistItem(
    val playlistId: String,
    val video: Video,
    val position: Int,
    val addedAt: Long,
)
