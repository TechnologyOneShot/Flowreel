package com.flowreel.core.player

import com.flowreel.core.model.error.DomainError

/** One-shot signals a screen reacts to once, distinct from continuous [PlaybackState] polling. */
sealed interface PlayerEvent {
    data class MediaItemTransition(val mediaId: String?) : PlayerEvent
    data object PlaybackEnded : PlayerEvent
    data class PlaybackError(val error: DomainError) : PlayerEvent
}
