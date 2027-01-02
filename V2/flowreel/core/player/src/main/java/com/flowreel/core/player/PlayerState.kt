package com.flowreel.core.player

import com.flowreel.core.model.error.DomainError

/**
 * Section 16 lists IDLE/BUFFERING/READY/PLAYING/PAUSED/ENDED/ERROR. READY is
 * deliberately not exposed as its own state here: Media3's STATE_READY only
 * means "prepared and able to play" — combined with `playWhenReady` it's
 * always actually PLAYING or PAUSED from the UI's point of view, and no
 * screen in this app needs to distinguish a transient READY-but-neither
 * moment. Folding it into PLAYING/PAUSED is fewer states for every screen
 * that renders this to handle, with no loss of real information.
 */
enum class PlayerState { IDLE, BUFFERING, PLAYING, PAUSED, ENDED, ERROR }

enum class RepeatMode { OFF, ONE, ALL }

/** Section 16 — the continuously-updated playback snapshot every screen observes. */
data class PlaybackState(
    val currentMediaId: String? = null,
    val playerState: PlayerState = PlayerState.IDLE,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val bufferedPercentage: Int = 0,
    val playbackSpeed: Float = 1f,
    val volume: Float = 1f,
    val isMuted: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val error: DomainError? = null,
    /** The video heights the current stream really offers (empty until the player knows). Drives the quality menu. */
    val availableVideoHeights: List<Int> = emptyList(),
    /** The height cap the user chose, or null for Auto. */
    val maxVideoHeight: Int? = null,
)
