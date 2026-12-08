# Player architecture

## The abstraction (Section 16)

Every screen that touches playback depends on `com.flowreel.core.player.PlaybackManager`,
never on ExoPlayer or MediaController directly:

```
interface PlaybackManager {
    val state: StateFlow<PlaybackState>
    val events: SharedFlow<PlayerEvent>
    val player: StateFlow<Player?>   // see "The one interface change" below
    fun prepare(source: PlaybackSource, playWhenReady: Boolean = true)
    fun setQueue(sources: List<PlaybackSource>, startIndex: Int = 0, playWhenReady: Boolean = true)
    fun play(); fun pause(); fun seekTo(positionMs: Long)
    fun next(); fun previous()
    fun setSpeed(speed: Float); fun setVolume(volume: Float); fun toggleMute()
    fun setRepeatMode(mode: RepeatMode); fun toggleShuffle()
    fun stop()
    fun release()             // app-lifetime only
}
```

`PlaybackState` is a plain, immutable snapshot (`currentMediaId`, `playerState`,
`isPlaying`, `positionMs`, `durationMs`, `bufferedPositionMs`,
`bufferedPercentage`, `playbackSpeed`, `volume`, `isMuted`, `repeatMode`,
`shuffleEnabled`, `error`) — exactly the state list in Section 16, minus a
standalone `READY` value (folded into `PLAYING`/`PAUSED`; see the doc comment
on `PlayerState` for why that loses no real information).

## Phase 4: `MediaControllerPlaybackManager` + `FlowreelPlaybackService`

This is the real implementation as of Phase 4, replacing Phase 2/3's
`ExoPlayerPlaybackManager` (which owned a raw ExoPlayer directly and only
worked while the app was in the foreground).

```
Watch screen / mini-player
        │  (PlaybackManager interface)
        ▼
MediaControllerPlaybackManager        ← lives in the app's main process,
  (a thin client)                       app-scoped Hilt singleton
        │  MediaController
        ▼
FlowreelPlaybackService : MediaSessionService   ← owns the real ExoPlayer
  (a genuine Android Service)                     and MediaSession
```

- **The player and MediaSession live in the service, not in the manager.**
  This is what lets playback survive the Activity being destroyed, screen
  rotations, and — for permitted content — the app leaving the foreground
  entirely (Section 10/13). `MediaControllerPlaybackManager` never touches
  ExoPlayer; it only ever talks to a `MediaController`, which implements
  `androidx.media3.common.Player` just like a real player would.
- **The media notification and lock-screen controls (Section 11) are not
  hand-built.** `MediaSessionService` wires Media3's own
  `DefaultMediaNotificationProvider` automatically, which reads the
  notification's title/artist/artwork straight from the current
  `MediaItem`'s `MediaMetadata` — set once, in `PlayerMappers.toMediaItem()`,
  from `PlaybackSource.title/creatorName/artworkUrl`. There is no
  `NotificationCompat.Builder` anywhere in this codebase.
- **No custom `MediaSession.Callback` is set.** Media3's default callback
  already exposes the full Section 10 transport command set
  (PLAY/PAUSE/STOP/SEEK/NEXT/PREVIOUS/REPEAT/SHUFFLE) to every connected
  controller, including Bluetooth media buttons and Android Auto/Wear
  surfaces, without any app code.
- **Audio focus, transient loss, and noisy-audio-route handling (Section
  10)** are one-line ExoPlayer builder flags in `FlowreelPlaybackService.onCreate()`
  (`setAudioAttributes(..., handleAudioFocus = true)` and
  `setHandleAudioBecomingNoisy(true)`) — not hand-rolled `AudioManager`
  listener code. Phone-call interruptions are a transient audio-focus loss,
  covered by the same flag.
- **DRM is configured, not bypassed** — unchanged from Phase 2:
  `PlaybackSource.drmLicenseUrl` becomes a `MediaItem.DrmConfiguration`
  pointing ExoPlayer at the backend's own Widevine license server.

### The capability gate: `onTaskRemoved`

Section 10's real requirement isn't just "support background playback" —
it's "only for content the backend has actually authorized for it." The
service has no access to :core:data's repositories (and shouldn't; trusting
anything other than the server-issued flag would defeat the point of that
flag being backend-authoritative). So the flag rides along on the
`MediaItem` itself: `PlaybackSource.backgroundPlaybackAllowed` is written into
`MediaMetadata.extras` (see `MediaItemExtras`) when the item is built, and
`FlowreelPlaybackService.onTaskRemoved()` reads it straight back off the
currently-playing item when the user swipes the app away:

```kotlin
override fun onTaskRemoved(rootIntent: Intent?) {
    val allowsBackground = mediaSession?.player?.currentMediaItem
        ?.mediaMetadata?.extras
        ?.getBoolean(MediaItemExtras.KEY_BACKGROUND_PLAYBACK_ALLOWED, false) ?: false
    if (!allowsBackground) pauseAllPlayersAndStopSelf()
    // else: let MediaSessionService keep running in the foreground on its own.
}
```

This is the one place Section 4/23's capability model actually reaches all
the way down to the Android service layer.

### The one interface change

PLAYER.md previously claimed Phase 4 would need **zero** interface changes,
on the reasoning that `MediaController` also implements `Player`. That part
held — but it missed one real difference: `ExoPlayer.Builder().build()` is
**synchronous**; `MediaController.Builder(...).buildAsync()` is not. Binding
to a service, even one in the same process, is a genuine asynchronous step.

`getPlayer(): Player` (non-nullable, callable any time) could not honestly
represent that. It's now `val player: StateFlow<Player?>` — `null` until the
controller finishes connecting, which `WatchScreen` collects reactively and
renders a brief connecting state for, the same way it already handled
`BUFFERING`. In practice this resolves within a frame or two (binding to a
service in the same app process is fast), but pretending it was always
synchronous would have meant either blocking the main thread on the future
or silently dropping any command issued in that first moment — both worse
than a small, honest interface change. Every other method on the interface
is byte-for-byte what it was in Phase 2.

Commands issued before the controller connects are never dropped, either:
`MediaControllerPlaybackManager.withController()` suspends on a
`CompletableDeferred<MediaController>` until connection completes, then
applies them in call order — see that class's doc comment.

## Picture-in-Picture (Section 12) — Phase 5

Gated by the same server-authoritative capability model as background play.

```
WatchViewModel ── sets ──▶ PipSupport.eligibility  (only if video.pipAllowed)
MainActivity.onUserLeaveHint() ── reads ──▶ enterPictureInPictureMode(aspect 16:9)
MainActivity.onPictureInPictureModeChanged() ── writes ──▶ PipSupport.isInPipMode
WatchScreen ── reads isInPipMode ──▶ collapses to just the PlayerSurface
```

* `PipSupport` lives in `:core:player` because `:feature:watch` can't depend
  on `:app`, yet both sides must communicate.
* Eligibility is set when the Watch screen loads a `pipAllowed` video and
  cleared in `onCleared()` — so Home pressed while on Search never enters PiP.
* **One player instance**: PiP only changes the window; the same
  `MediaController` keeps rendering, so nothing is recreated (Rule 34).
* `PlayerSurface(lockAspectRatio = false)` in PiP, since the window already
  has the requested shape.
* Manifest: `supportsPictureInPicture` plus the `configChanges` that stop the
  Activity being recreated during the transition. API < 26 does nothing.
* **Not done / not verified:** custom in-window actions (play/pause
  `RemoteAction`s) need a `BroadcastReceiver` and on-device testing I can't do
  here, so they're deferred rather than shipped unverified. Whether the system
  shows default transport controls from the active `MediaSession` varies by
  Android version and OEM — don't rely on it. Aspect ratio is fixed at 16:9
  (the model carries no per-video ratio).

### PiP manual test checklist (Section 12)
Home button · app switcher · rotation · background/foreground · lock/unlock ·
PiP → fullscreen · PiP → close · a video with `pipAllowed = false` must NOT
enter PiP · leaving Watch for Search then pressing Home must NOT enter PiP.

## What's NOT built yet

- **Queue persistence** — `setQueue()` works for an in-memory session queue
  (Section 51); nothing persists a queue across process death yet.
- **Quality/caption *selection* UI** — captions are wired into the
  `MediaItem` and will render via Media3's default `PlayerView` controls if
  the user reaches for them; a dedicated Flowreel-styled picker dialog for
  either quality or captions doesn't exist yet.
- **Deep-linking the notification to the exact playing video** — the
  notification's tap target currently opens the app's default launch
  screen (via `packageManager.getLaunchIntentForPackage`), not a direct
  `flowreel://video/{id}` deep link to the Watch screen for whatever's
  playing. `MediaSession.setSessionActivity()` can be updated at runtime
  per media item; wiring that up is a documented, deferred polish item
  rather than something this phase needed to block on.
