package com.flowreel.feature.home

import com.flowreel.core.model.Video
import com.flowreel.core.model.VideoCategory

/**
 * The feed itself is a `Flow<PagingData<Video>>`, collected separately via
 * `collectAsLazyPagingItems()` (Section 33 — Paging state has its own
 * LoadState machinery; duplicating it into this class would be a second,
 * competing source of truth). This state covers everything around the feed:
 * the topic chips, the Continue Watching row, and offline banner visibility.
 */
data class HomeUiState(
    val categories: List<VideoCategory> = VideoCategory.entries.filterNot { it == VideoCategory.OTHER },
    val selectedCategory: VideoCategory? = null,
    val continueWatching: List<Video> = emptyList(),
    val isOffline: Boolean = false,
)
