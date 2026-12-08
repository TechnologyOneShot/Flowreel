package com.flowreel.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Cached metadata for a video (Section 20). This is a *cache* of what the
 * backend returned, not the source of truth — see Section 18 (cache
 * invalidation is explicit, driven by [fetchedAt], not implicit TTL magic).
 */
@Entity(
    tableName = "videos",
    indices = [
        Index(value = ["creatorId"]),
        Index(value = ["category"]),
        Index(value = ["fetchedAt"]),
    ],
)
data class VideoEntity(
    @PrimaryKey val id: String,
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
    val isSaved: Boolean,
    val isLiked: Boolean,
    val streamOnly: Boolean,
    val backgroundPlaybackAllowed: Boolean,
    val pipAllowed: Boolean,
    val offlineAllowed: Boolean,
    val downloadToDeviceAllowed: Boolean,
    val captionsAvailable: Boolean,
    val adsEnabled: Boolean,
    val availableQualitiesCsv: String,
    val fetchedAt: Long,
)
