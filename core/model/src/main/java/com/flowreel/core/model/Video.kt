package com.flowreel.core.model

import kotlin.time.Duration

/**
 * A playable item as understood by the UI/domain layers. Never constructed
 * directly from a network or database row — see the mappers in :core:data.
 */
data class Video(
    val id: String,
    val title: String,
    val description: String,
    val thumbnailUrl: String,
    val duration: Duration,
    val creatorId: String,
    val creatorName: String,
    val creatorAvatarUrl: String,
    val viewCount: Long,
    val likeCount: Long,
    val publishedAt: Long, // epoch millis
    val category: VideoCategory,
    val providerType: MediaProviderType,
    val progress: VideoProgress?,
    /**
     * Mirrors whatever the backend last reported for this field. Not
     * currently surfaced by any screen — Section 53's actual "save for
     * later" feature is the locally-stored Watch Later list
     * ([com.flowreel.core.data.repository.WatchLaterRepository]), not this
     * flag. Kept on the model since the backend contract still returns it
     * and a future feature may give it real meaning; see ARCHITECTURE.md.
     */
    val isSaved: Boolean,
    val isLiked: Boolean,
    val capabilities: PlaybackCapabilities,
)

/**
 * Playback progress for "continue watching" (Section 17). [fractionWatched]
 * is pre-computed so the UI never has to divide by a possibly-zero duration.
 */
data class VideoProgress(
    val positionMillis: Long,
    val durationMillis: Long,
    val fractionWatched: Float,
    val isCompleted: Boolean,
)
