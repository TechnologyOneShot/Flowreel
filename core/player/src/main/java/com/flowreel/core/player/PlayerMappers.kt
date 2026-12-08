package com.flowreel.core.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.flowreel.core.model.PlaybackSource
import com.flowreel.core.model.error.DomainError

internal fun Int.toPlayerState(playWhenReady: Boolean): PlayerState = when (this) {
    Player.STATE_IDLE -> PlayerState.IDLE
    Player.STATE_BUFFERING -> PlayerState.BUFFERING
    Player.STATE_READY -> if (playWhenReady) PlayerState.PLAYING else PlayerState.PAUSED
    Player.STATE_ENDED -> PlayerState.ENDED
    else -> PlayerState.IDLE
}

internal fun RepeatMode.toMedia3RepeatMode(): Int = when (this) {
    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
}

/**
 * Section 39/62 — the DRM branch below configures the OFFICIAL Widevine
 * license exchange ExoPlayer performs against the backend's own license
 * server (`drmLicenseUrl`, issued by :core:data from a real backend
 * response). This is how DRM-protected first-party content is played
 * *correctly*; it is not, and cannot be used as, a DRM bypass — ExoPlayer
 * refuses to render frames without a valid license response.
 *
 * Section 11 — title/artist/artwork here are what
 * `DefaultMediaNotificationProvider` (wired automatically by
 * `MediaSessionService`) reads to build the media notification and
 * lock-screen metadata; there is no separate, hand-written notification
 * builder anywhere in this codebase. Section 10 — the extras Bundle is how
 * `backgroundPlaybackAllowed` reaches the playback service itself; see
 * [MediaItemExtras]'s doc comment for why that's necessary.
 */
internal fun PlaybackSource.toMediaItem(): MediaItem {
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(creatorName)
        .setArtworkUri(Uri.parse(artworkUrl))
        .setExtras(
            Bundle().apply {
                putBoolean(MediaItemExtras.KEY_BACKGROUND_PLAYBACK_ALLOWED, backgroundPlaybackAllowed)
            },
        )
        .build()

    return MediaItem.Builder()
        .setMediaId(videoId)
        .setUri(streamUrl)
        .setMimeType(mimeType)
        .setMediaMetadata(metadata)
        .apply {
            if (captionTracks.isNotEmpty()) {
                setSubtitleConfigurations(
                    captionTracks.map { track ->
                        MediaItem.SubtitleConfiguration.Builder(Uri.parse(track.url))
                            .setMimeType(MimeTypes.TEXT_VTT)
                            .setLanguage(track.languageCode)
                            .setLabel(track.label)
                            .build()
                    },
                )
            }
            if (drmLicenseUrl != null) {
                setDrmConfiguration(
                    MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                        .setLicenseUri(drmLicenseUrl)
                        .build(),
                )
            }
        }
        .build()
}

/**
 * What to tell the user about a Media3 failure. Until now every failure — a dead network, a missing
 * file, an unsupported format — was reported as the same vague sentence, and the cause was thrown
 * away. A takes-an-Int function so it can be unit-tested without building a PlaybackException
 * (which needs the Android framework).
 */
internal fun playbackErrorFor(errorCode: Int): DomainError.Playback = when (errorCode) {
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
        DomainError.Playback(message = "Couldn't load this video. Check your internet connection and try again.", isRecoverable = true)
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
        DomainError.Playback(message = "This video isn't available right now. Try again in a moment.", isRecoverable = true)
    PlaybackException.ERROR_CODE_DRM_UNSUPPORTED_SCHEME ->
        DomainError.Playback(message = "This video can't be played on this device.", isRecoverable = false)
    else ->
        DomainError.Playback(message = "This video can't be played right now.", isRecoverable = true)
}
