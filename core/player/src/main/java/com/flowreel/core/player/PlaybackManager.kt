package com.flowreel.core.player

import androidx.media3.common.Player
import com.flowreel.core.model.PlaybackSource
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Section 16 — the single facade the rest of the app uses for playback.
 * Backed by [MediaControllerPlaybackManager] as of Phase 4: a
 * [androidx.media3.session.MediaController] bound to
 * [com.flowreel.core.player.service.FlowreelPlaybackService], which is what
 * makes background playback, the media notification, and lock-screen
 * controls possible (Section 10/11/13). Phase 2/3 used a raw, locally-owned
 * ExoPlayer instead — see PLAYER.md for the full history and the one
 * interface change that swap required.
 *
 * Section 9/34/35 — bound as an application-scoped singleton (see
 * PlayerModule) so the same client backs the Watch screen AND the
 * mini-player; navigating away from Watch never recreates or releases it.
 */
interface PlaybackManager {
    val state: StateFlow<PlaybackState>
    val events: SharedFlow<PlayerEvent>

    /**
     * `null` until the [androidx.media3.session.MediaController] finishes
     * connecting to the playback service — a genuinely asynchronous step
     * that Phase 2/3's synchronous, locally-built `ExoPlayer` never had.
     * Callers that need to attach a rendering surface (`PlayerSurface`)
     * collect this and render once it's non-null, instead of assuming a
     * `Player` is always immediately available.
     */
    val player: StateFlow<Player?>

    fun prepare(source: PlaybackSource, playWhenReady: Boolean = true)
    fun setQueue(sources: List<PlaybackSource>, startIndex: Int = 0, playWhenReady: Boolean = true)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun next()
    fun previous()
    fun setSpeed(speed: Float)
    fun setVolume(volume: Float)
    fun toggleMute()
    fun setRepeatMode(mode: RepeatMode)
    fun toggleShuffle()

    /** Section 9 — the mini-player's close gesture: fully clears the current media so the mini-player disappears, without releasing the client (see [release]). */
    fun stop()

    /** App-lifetime only — never call this from a screen's ViewModel.onCleared(). */
    fun release()

    /**
     * Caps the video resolution (adaptive streams only; a single-quality file has nothing to choose). `null` removes the cap: Auto.
     */
    fun setMaxVideoHeight(height: Int?)
}
