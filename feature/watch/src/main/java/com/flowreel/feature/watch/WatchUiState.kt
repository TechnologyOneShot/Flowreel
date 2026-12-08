package com.flowreel.feature.watch

import com.flowreel.core.model.Video
import com.flowreel.core.model.error.DomainError

/**
 * Deliberately does NOT include play position/buffering/speed — those come
 * straight from `PlaybackManager.state` (a separate StateFlow the Watch
 * screen also collects) so the 500ms position ticker never triggers a
 * recomposition of the title/description/related-videos section (Rule 7).
 */
sealed interface WatchUiState {
    data object Loading : WatchUiState

    data class Success(
        val video: Video,
        val relatedVideos: List<Video> = emptyList(),
        val isInWatchLater: Boolean = false,
        /** Set when fetching the actual stream failed even though the video's metadata loaded fine. */
        val playbackSourceError: DomainError? = null,
    ) : WatchUiState

    data class Error(val error: DomainError) : WatchUiState
}
