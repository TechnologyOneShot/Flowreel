package com.flowreel.core.data.mapper

import com.flowreel.core.database.entity.PlaylistEntity
import com.flowreel.core.model.Playlist
import com.flowreel.core.network.dto.PlaylistDto

fun PlaylistDto.toEntity(updatedAt: Long): PlaylistEntity = PlaylistEntity(
    id = id,
    title = title,
    description = description,
    thumbnailUrl = thumbnailUrl,
    itemCount = itemCount,
    ownerId = ownerId,
    updatedAt = updatedAt,
)

fun PlaylistEntity.toDomain(): Playlist = Playlist(
    id = id,
    title = title,
    description = description,
    thumbnailUrl = thumbnailUrl,
    itemCount = itemCount,
    ownerId = ownerId,
)
