package com.flowreel.core.player

/**
 * Section 4/23/10 — [com.flowreel.core.player.service.FlowreelPlaybackService]
 * runs as its own Android component and has no access to :core:data's
 * repositories (nor should it reach for any — a service deciding for itself
 * which backend to trust would undermine the whole point of the capability
 * flags being server-authoritative). The only way a capability flag reaches
 * the service is by riding along on the [androidx.media3.common.MediaItem]
 * itself, via its [androidx.media3.common.MediaMetadata] extras — this
 * object is the shared key both sides (writer: [toMediaItem], reader: the
 * service's `onTaskRemoved`) agree on.
 */
internal object MediaItemExtras {
    const val KEY_BACKGROUND_PLAYBACK_ALLOWED = "com.flowreel.core.player.BACKGROUND_PLAYBACK_ALLOWED"
}
