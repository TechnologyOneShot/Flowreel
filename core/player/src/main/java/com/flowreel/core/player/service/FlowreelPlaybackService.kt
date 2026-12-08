package com.flowreel.core.player.service

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.flowreel.core.player.MediaItemExtras

/**
 * Section 10/11/13 — the actual Android component that makes background
 * playback, the media notification, and lock-screen controls possible. The
 * real ExoPlayer and MediaSession live HERE, not in
 * [com.flowreel.core.player.MediaControllerPlaybackManager] — that class is
 * just a thin client the rest of the app talks to. This is what lets
 * playback survive the hosting Activity being destroyed, screen rotations,
 * and the app being backgrounded (for content the backend has actually
 * authorized for it — see [onTaskRemoved]).
 *
 * No custom [MediaSession.Callback] is set: Media3's default callback
 * already exposes standard transport commands (PLAY/PAUSE/STOP/SEEK/
 * NEXT/PREVIOUS/REPEAT/SHUFFLE — Section 10's full list) to every connected
 * controller without any code here, and `MediaSessionService` wires
 * `DefaultMediaNotificationProvider` automatically — there is no
 * hand-rolled `NotificationCompat.Builder` anywhere in this codebase.
 * Bluetooth media-button routing and phone-call audio-focus interruptions
 * (Section 10) are likewise handled by the `AudioAttributes`/audio-focus
 * configuration below, not by app code reacting to broadcasts.
 */
class FlowreelPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        val player = ExoPlayer.Builder(this)
            // Section 10 — "handle audio focus loss / transient loss": this
            // single flag makes ExoPlayer request, duck on transient loss
            // (e.g. a notification sound), and pause/resume around focus
            // changes automatically — no manual AudioManager code needed.
            .setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ true)
            // Section 10 — "handle noisy audio route" (headphones unplugged
            // mid-playback): ExoPlayer pauses automatically when this is set.
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        val sessionActivityIntent = packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
            PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        mediaSession = MediaSession.Builder(this, player)
            .apply { if (sessionActivityIntent != null) setSessionActivity(sessionActivityIntent) }
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    /**
     * Section 10 — "handle app backgrounding" the way the capability model
     * actually requires: only keep running as a foreground service (with
     * the notification, continuing to play) if the CURRENTLY PLAYING
     * video's own `backgroundPlaybackAllowed` flag says so. This service
     * has no access to :core:data's repositories — and shouldn't; trusting
     * anything other than the server-issued flag riding along on the
     * MediaItem itself (see [MediaItemExtras]) would undermine the whole
     * point of that flag being backend-authoritative (Section 4/23).
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        val allowsBackground = player?.currentMediaItem
            ?.mediaMetadata
            ?.extras
            ?.getBoolean(MediaItemExtras.KEY_BACKGROUND_PLAYBACK_ALLOWED, false)
            ?: false

        if (player == null || player.mediaItemCount == 0 || !allowsBackground) {
            pauseAllPlayersAndStopSelf()
        }
        // else: intentionally do nothing. MediaSessionService keeps this
        // service in the foreground with its notification, and playback
        // continues, entirely on its own.
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
