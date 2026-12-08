package com.flowreel.core.database.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "playlist_items",
    primaryKeys = ["playlistId", "videoId"],
    indices = [Index(value = ["playlistId"]), Index(value = ["videoId"])],
)
data class PlaylistItemEntity(
    val playlistId: String,
    val videoId: String,
    val position: Int,
    val addedAt: Long,
)
