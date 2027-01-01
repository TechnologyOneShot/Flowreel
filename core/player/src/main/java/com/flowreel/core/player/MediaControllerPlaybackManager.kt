package com.flowreel.core.player

import androidx.media3.common.C
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import com.flowreel.core.common.logging.AppLogger
import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.model.PlaybackSource
import com.flowreel.core.model.error.DomainError
import com.flowreel.core.player.service.FlowreelPlaybackService
import com.google.common.util.concurrent.MoreExecutors
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 4's `PlaybackManager`: binds to [FlowreelPlaybackService] via a
 * [MediaController] instead of owning a raw ExoPlayer directly, which is
 * what gets the app background playback, the media notification, and
 * lock-screen controls (Section 10/11/13). The real player and MediaSession
 * live in the service, not here — this class is a thin client that forwards
 * commands to whatever controller it's connected to and republishes the
 * controller's callbacks as [PlaybackState]/[PlayerEvent].
 *
 * `MediaController.Builder(...).buildAsync()` is asynchronous, unlike Phase
 * 2/3's synchronous `ExoPlayer.Builder().build()` — see [connect] and
 * [withController]. Commands issued before the controller connects are
 * never dropped: [withController] suspends on a [CompletableDeferred] until
 * it's ready, then applies them in the order they were called.
 */
@Singleton
class MediaControllerPlaybackManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val logger: AppLogger,
) : PlaybackManager {

    private val managerScope = CoroutineScope(SupervisorJob() + dispatchers.main)
    private val controllerDeferred = CompletableDeferred<MediaController>()
    private var positionTickerJob: Job? = null
    private var connectedController: MediaController? = null

    private val _player = MutableStateFlow<Player?>(null)
    override val player: StateFlow<Player?> = _player.asStateFlow()

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 8)
    override val events: SharedFlow<PlayerEvent> = _events.asSharedFlow()

    init {
        connect()
    }

    private fun connect() {
        val sessionToken = SessionToken(context, ComponentName(context, FlowreelPlaybackService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        future.addListener(
            {
                try {
                    val controller = future.get()
                    attachListener(controller)
                    connectedController = controller
                    _player.value = controller
                    controllerDeferred.complete(controller)
                } catch (e: Exception) {
                    // Nothing can play without the playback service. Report it (and the cause, in logcat)
                    // instead of crashing here, or leaving every later call waiting for ever.
                    logger.e(TAG, "Couldn't connect to the playback service", e)
                    controllerDeferred.completeExceptionally(e)
                    val error = DomainError.Playback(
                        message = "The video player couldn't start. Please close and reopen the app.",
                        isRecoverable = false,
                    )
                    _state.update { it.copy(playerState = PlayerState.ERROR, error = error) }
                    managerScope.launch { _events.emit(PlayerEvent.PlaybackError(error)) }
                }
            },
            MoreExecutors.directExecutor(),
        )
    }

    private fun attachListener(controller: MediaController) {
        controller.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                // After a failure Media3 drops to IDLE; that must not wipe out the ERROR state the
                // screen is about to show a message and a Retry button for.
                val failed = controller.playerError != null
                _state.update {
                    it.copy(playerState = if (failed) PlayerState.ERROR else playbackState.toPlayerState(controller.playWhenReady))
                }
                if (playbackState == Player.STATE_ENDED) {
                    managerScope.launch { _events.emit(PlayerEvent.PlaybackEnded) }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) startPositionTicker(controller) else stopPositionTicker()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                _state.update { it.copy(currentMediaId = mediaItem?.mediaId) }
                managerScope.launch { _events.emit(PlayerEvent.MediaItemTransition(mediaItem?.mediaId)) }
            }

            override fun onPlayerError(error: PlaybackException) {
                // The cause used to be discarded here, which made "the video won't play" undiagnosable.
                logger.e(TAG, "Playback error ${error.errorCodeName} (${error.errorCode}) for ${controller.currentMediaItem?.mediaId}", error)
                val domainError = playbackErrorFor(error.errorCode)
                _state.update { it.copy(playerState = PlayerState.ERROR, error = domainError) }
                managerScope.launch { _events.emit(PlayerEvent.PlaybackError(domainError)) }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val heights = ArrayList<Int>()
                for (group in tracks.groups) {
                    if (group.type != C.TRACK_TYPE_VIDEO) continue
                    for (i in 0 until group.length) {
                        if (!group.isTrackSupported(i)) continue
                        val height = group.getTrackFormat(i).height
                        if (height > 0) heights.add(height)
                    }
                }
                _state.update { it.copy(availableVideoHeights = heights.distinct().sorted()) }
            }

            override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
                val cap = parameters.maxVideoHeight
                _state.update { it.copy(maxVideoHeight = if (cap == Int.MAX_VALUE) null else cap) }
            }

            override fun onVolumeChanged(volume: Float) {
                _state.update { it.copy(volume = volume) }
            }
        })
    }

    override fun prepare(source: PlaybackSource, playWhenReady: Boolean) {
        _state.update { it.copy(currentMediaId = source.videoId, error = null, playerState = PlayerState.BUFFERING, availableVideoHeights = emptyList()) }
        withController { controller ->
            controller.setMediaItem(source.toMediaItem())
            controller.playWhenReady = playWhenReady
            controller.prepare()
        }
    }

    override fun setQueue(sources: List<PlaybackSource>, startIndex: Int, playWhenReady: Boolean) {
        if (sources.isEmpty()) return
        withController { controller ->
            controller.setMediaItems(sources.map { it.toMediaItem() }, startIndex.coerceIn(sources.indices), 0L)
            controller.playWhenReady = playWhenReady
            controller.prepare()
        }
    }

    override fun play() = withController { it.play() }

    override fun pause() = withController { it.pause() }

    override fun seekTo(positionMs: Long) {
        withController { it.seekTo(positionMs) }
        _state.update { it.copy(positionMs = positionMs) }
    }

    override fun next() = withController { if (it.hasNextMediaItem()) it.seekToNextMediaItem() }

    override fun previous() = withController { if (it.hasPreviousMediaItem()) it.seekToPreviousMediaItem() }

    override fun setSpeed(speed: Float) {
        withController { it.setPlaybackSpeed(speed) }
        _state.update { it.copy(playbackSpeed = speed) }
    }

    override fun setVolume(volume: Float) {
        withController { it.volume = volume.coerceIn(0f, 1f) }
    }

    override fun toggleMute() {
        val nowMuted = !_state.value.isMuted
        withController { it.volume = if (nowMuted) 0f else 1f }
        _state.update { it.copy(isMuted = nowMuted) }
    }

    override fun setRepeatMode(mode: RepeatMode) {
        withController { it.repeatMode = mode.toMedia3RepeatMode() }
        _state.update { it.copy(repeatMode = mode) }
    }

    override fun toggleShuffle() {
        val enabled = !(_player.value?.shuffleModeEnabled ?: false)
        withController { it.shuffleModeEnabled = enabled }
        _state.update { it.copy(shuffleEnabled = enabled) }
    }
    override fun setMaxVideoHeight(height: Int?) = withController { controller ->
        val builder = controller.trackSelectionParameters.buildUpon()
        if (height == null) builder.clearVideoSizeConstraints() else builder.setMaxVideoSize(Int.MAX_VALUE, height)
        controller.trackSelectionParameters = builder.build()
    }


    override fun stop() {
        stopPositionTicker()
        withController {
            it.stop()
            it.clearMediaItems()
        }
        _state.update { PlaybackState() }
    }

    override fun release() {
        stopPositionTicker()
        connectedController?.release()
        connectedController = null
        _player.value = null
    }

    /** Applies immediately if already connected; otherwise suspends until connection completes, then applies — never drops a command. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun withController(action: (MediaController) -> Unit) {
        if (controllerDeferred.isCompleted) {
            // A failed connection leaves nothing to act on (it was reported in connect()).
            runCatching { controllerDeferred.getCompleted() }.onSuccess(action)
        } else {
            managerScope.launch { runCatching { controllerDeferred.await() }.onSuccess(action) }
        }
    }

    private fun startPositionTicker(controller: MediaController) {
        stopPositionTicker()
        positionTickerJob = managerScope.launch {
            while (true) {
                _state.update {
                    it.copy(
                        positionMs = controller.currentPosition,
                        durationMs = controller.duration.coerceAtLeast(0L),
                        bufferedPositionMs = controller.bufferedPosition,
                        bufferedPercentage = controller.bufferedPercentage,
                    )
                }
                delay(POSITION_TICK_MS)
            }
        }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    companion object {
        // Section 17/65 — frequent enough for a smooth seek bar, far too
        // infrequent to matter for battery. Drives ONLY in-memory
        // PlaybackState — never a database write (see HistoryRepository).
        private const val POSITION_TICK_MS = 500L
        private const val TAG = "PlaybackManager"
    }
}
