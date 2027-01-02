package com.flowreel.feature.watch

import com.flowreel.core.player.PlayerState
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.flowreel.core.common.di.ApplicationScope
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.data.mapper.toPlaybackSource
import com.flowreel.core.data.repository.AuthRepository
import com.flowreel.core.data.repository.CommentRepository
import com.flowreel.core.data.repository.CreatorRepository
import com.flowreel.core.data.repository.DownloadRepository
import com.flowreel.core.data.repository.HistoryRepository
import com.flowreel.core.data.repository.PlaylistRepository
import com.flowreel.core.data.repository.SettingsRepository
import com.flowreel.core.data.repository.VideoRepository
import com.flowreel.core.data.repository.WatchLaterRepository
import com.flowreel.core.data.util.normalizeComment
import com.flowreel.core.model.Comment
import com.flowreel.core.model.Creator
import com.flowreel.core.model.DownloadItem
import com.flowreel.core.model.Playlist
import com.flowreel.core.model.Video
import com.flowreel.core.model.error.DomainError
import com.flowreel.core.player.PlaybackManager
import com.flowreel.core.player.PlaybackState
import com.flowreel.core.player.PlayerEvent
import com.flowreel.core.player.pip.PipSupport
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Must match [com.flowreel.app.navigation.FlowreelDestination.Watch.ARG_VIDEO_ID] in the :app nav graph. */
private const val VIDEO_ID_ARG = "videoId"
private const val PROGRESS_WRITE_INTERVAL_MS = 10_000L

// Section 17 — anything at or beyond this fraction is treated as finished: resume is skipped, playback starts from 0.
private const val RESUME_COMPLETION_THRESHOLD = 0.95f

@HiltViewModel
class WatchViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val videoRepository: VideoRepository,
    private val historyRepository: HistoryRepository,
    private val watchLaterRepository: WatchLaterRepository,
    private val downloadRepository: DownloadRepository,
    private val settingsRepository: SettingsRepository,
    private val authRepository: AuthRepository,
    private val creatorRepository: CreatorRepository,
    private val commentRepository: CommentRepository,
    private val playlistRepository: PlaylistRepository,
    private val playbackManager: PlaybackManager,
    private val pipSupport: PipSupport,
    @ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    private val videoId: String =
        checkNotNull(savedStateHandle[VIDEO_ID_ARG]) { "WatchViewModel requires a $VIDEO_ID_ARG argument" }

    private val _uiState = MutableStateFlow<WatchUiState>(WatchUiState.Loading)
    val uiState: StateFlow<WatchUiState> = _uiState.asStateFlow()

    /** The quality menu's choice: cap the video height, or null for Auto. */
    fun setMaxVideoHeight(height: Int?) = playbackManager.setMaxVideoHeight(height)

    // ---- Fullscreen (Section 12) ----
    // Held here, not in the UI, so it survives rotation. Entering or leaving it never touches the player.
    private val fullscreen = FullscreenModel()
    val isFullscreen: StateFlow<Boolean> = fullscreen.isFullscreen

    fun enterFullscreen() = fullscreen.enter()

    fun exitFullscreen() = fullscreen.exit()

    // ---- Picture-in-picture ownership (Section 12) ----
    // Several Watch screens can be on the back stack at once, but there is one app-wide PiP switch. This screen
    // may only touch it while it is the active (resumed) screen, and may only clear what it set itself.
    private var screenActive = false
    private var pipAllowed = false

    /** The screen was resumed / is on top: claim PiP eligibility for THIS video. */
    fun onScreenActive() {
        screenActive = true
        claimPipIfActive()
    }

    /** The screen paused or left composition: give eligibility up (a no-op if another screen already took over). */
    fun onScreenInactive() {
        screenActive = false
        pipSupport.release(this)
    }

    private fun claimPipIfActive() {
        if (screenActive) pipSupport.claim(owner = this, eligible = pipAllowed)
    }

    // ---- Loading the video, and Retry ----
    private val loader = VideoLoadController(
        scope = viewModelScope,
        state = _uiState,
        fetch = { videoRepository.getVideo(videoId) },
        onLoaded = ::onVideoLoaded,
    )

    /**
     * Retry for a video whose *details* failed to load. Re-fetches the same video in this same screen; it does
     * nothing unless the screen is showing an error, and never starts a second request while one is running.
     * (A failure of the *player* has its own [retryPlayback].)
     */
    fun retryLoad() {
        loader.retry()
    }

    private suspend fun onVideoLoaded(video: Video) {
        // Only claim PiP if this screen is the active one; a screen the user has already left must not touch it.
        pipAllowed = video.capabilities.pipAllowed
        claimPipIfActive()
        creatorId.value = video.creatorId
        // Refresh the uploader (and with it, whether you follow them);
        // a failure just leaves the cached copy showing.
        viewModelScope.launch { creatorRepository.getCreator(video.creatorId) }
        startPlaybackIfNeeded()
        loadRelated()
    }

    /** Collected directly by the screen alongside [uiState] — see WatchUiState's doc comment for why they're separate. */
    val playbackState: StateFlow<PlaybackState> = playbackManager.state

    /** `null` until the MediaController finishes connecting — see PlaybackManager.player's doc comment. The screen renders PlayerSurface once this is non-null. */
    val player: StateFlow<Player?> = playbackManager.player

    /** Section 12 — the screen collapses to just the player surface while this is true; see PipSupport's doc comment. */
    val isInPipMode: StateFlow<Boolean> = pipSupport.isInPipMode

    /** Section 30 — this video's download, if one exists in any state; drives the Download button's label and enabled state. */
    val downloadItem: StateFlow<DownloadItem?> = downloadRepository.observeDownloads()
        .map { downloads -> downloads.firstOrNull { it.videoId == videoId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _downloadError = MutableStateFlow<DomainError?>(null)

    /** Section 29 — shown once as a dialog (e.g. "Download is not allowed for this video."), then cleared via [dismissDownloadError]. */
    val downloadError: StateFlow<DomainError?> = _downloadError.asStateFlow()

    // Section 50 — a one-shot "go play this next". The screen collects it and
    // navigates; the ViewModel never holds a NavController.
    private val _autoplayNext = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val autoplayNext: SharedFlow<String> = _autoplayNext.asSharedFlow()

    /** Section 32 — like, subscribe and comment need an account; the screen sends signed-out users to sign in instead of letting a tap do nothing. */
    val isSignedIn: StateFlow<Boolean> = authRepository.observeCurrentUser()
        .map { it.isSignedIn }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val creatorId = MutableStateFlow<String?>(null)

    /** Section 8 — the uploader, observed from Room so the Subscribe button reflects the repository's own state. */
    val creator: StateFlow<Creator?> = creatorId
        .flatMapLatest { id -> if (id == null) flowOf(null) else creatorRepository.observeCreator(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Section 8 — comments, paged. A video with comments turned off surfaces as a load error the screen shows as "turned off". */
    val comments: Flow<PagingData<Comment>> = commentRepository.commentsPaged(videoId).cachedIn(viewModelScope)

    private val _isPostingComment = MutableStateFlow(false)
    val isPostingComment: StateFlow<Boolean> = _isPostingComment.asStateFlow()

    private val _commentPosted = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Fired once per successful post; the screen clears its draft and refreshes the list. */
    val commentPosted: SharedFlow<Unit> = _commentPosted.asSharedFlow()

    private val _actionError = MutableStateFlow<DomainError?>(null)

    /** A failed like/subscribe/comment, shown once as a dialog then cleared via [dismissActionError]. */
    val actionError: StateFlow<DomainError?> = _actionError.asStateFlow()

    /**
     * Section 53 — the signed-in user's playlists, for the "add to playlist"
     * picker; empty when signed out. Only collected while the picker is open,
     * so merely watching a video never triggers the playlists request.
     */
    val playlists: StateFlow<List<Playlist>> = authRepository.observeCurrentUser()
        .flatMapLatest { user ->
            if (user.isSignedIn) playlistRepository.observePlaylists(user.id) else flowOf(emptyList<Playlist>())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _addedToPlaylist = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Emits the playlist's title once this video has been added, so the screen can confirm it. */
    val addedToPlaylist: SharedFlow<String> = _addedToPlaylist.asSharedFlow()

    init {
        loader.start()
        observeWatchLaterState()
        observePlaybackForProgressWrites()
        observePlaybackEnded()
    }

    fun togglePlayPause() {
        if (playbackManager.state.value.isPlaying) playbackManager.pause() else playbackManager.play()
    }

    fun seekTo(positionMs: Long) = playbackManager.seekTo(positionMs)

    fun setSpeed(speed: Float) = playbackManager.setSpeed(speed)

    fun retryPlayback() {
        viewModelScope.launch { startPlaybackIfNeeded() }
    }

    fun toggleLike() {
        val current = _uiState.value as? WatchUiState.Success ?: return
        val newValue = !current.video.isLiked
        _uiState.value = current.copy(video = current.video.copy(isLiked = newValue)) // optimistic (Section 36)
        viewModelScope.launch {
            val result = videoRepository.setLiked(videoId, newValue)
            if (result is DataResult.Error) {
                // The server refused (or was unreachable): undo the optimistic
                // flip so the button never claims something that isn't true.
                (_uiState.value as? WatchUiState.Success)?.let {
                    _uiState.value = it.copy(video = it.video.copy(isLiked = !newValue))
                }
                _actionError.value = result.error
            }
        }
    }

    /** Section 53 — Watch Later is a purely local list; the Flow from [observeWatchLaterState] reflects this write almost instantly, so no optimistic update is needed here unlike [toggleLike]'s network round trip. */
    fun toggleWatchLater() {
        val current = _uiState.value as? WatchUiState.Success ?: return
        viewModelScope.launch {
            if (current.isInWatchLater) watchLaterRepository.remove(videoId) else watchLaterRepository.add(videoId)
        }
    }

    /**
     * Section 54 — never starts a transfer itself: [DownloadRepository.requestDownload]
     * always asks the backend for authorization first, and an unauthorized
     * response comes back as a typed [DomainError.Permission] shown to the
     * user, never silently ignored.
     */
    fun onDownloadClick() {
        viewModelScope.launch {
            val result = downloadRepository.requestDownload(videoId)
            if (result is DataResult.Error) _downloadError.value = result.error
        }
    }

    fun dismissDownloadError() {
        _downloadError.value = null
    }

    /** The Room-backed [Creator.isSubscribed] only flips once the server accepted the change, so a failure leaves the button honest. */
    fun toggleSubscribe() {
        val uploader = creator.value ?: return
        viewModelScope.launch {
            val result = creatorRepository.setSubscribed(uploader.id, !uploader.isSubscribed)
            if (result is DataResult.Error) _actionError.value = result.error
        }
    }

    fun postComment(text: String) {
        val clean = normalizeComment(text) ?: return
        if (_isPostingComment.value) return
        _isPostingComment.value = true
        viewModelScope.launch {
            when (val result = commentRepository.postComment(videoId, clean)) {
                is DataResult.Success -> _commentPosted.emit(Unit)
                is DataResult.Error -> _actionError.value = result.error
            }
            _isPostingComment.value = false
        }
    }

    fun dismissActionError() {
        _actionError.value = null
    }

    fun addToPlaylist(playlist: Playlist) {
        viewModelScope.launch {
            when (val result = playlistRepository.addItem(playlist.id, videoId)) {
                is DataResult.Success -> _addedToPlaylist.emit(playlist.title)
                is DataResult.Error -> _actionError.value = result.error
            }
        }
    }

    /** Lets the related-videos row use the same one-way "save" action Home/Search's VideoCard uses. */
    fun saveToWatchLater(otherVideoId: String) {
        viewModelScope.launch { watchLaterRepository.add(otherVideoId) }
    }

    private fun observeWatchLaterState() {
        watchLaterRepository.observeIsSaved(videoId)
            .onEach { isSaved ->
                val current = _uiState.value as? WatchUiState.Success ?: return@onEach
                _uiState.value = current.copy(isInWatchLater = isSaved)
            }
            .launchIn(viewModelScope)
    }

    private suspend fun startPlaybackIfNeeded() {
        // Section 9/34 — the player is an app-singleton; if this exact video
        // is already loaded (the user backed out and came straight back in,
        // for instance), don't tear it down and re-fetch a signed stream URL
        // that may itself have since expired for no reason.
        // ...but NOT if that attempt ended in an error. "Already loaded" was true even for a video
        // that had failed, so Retry returned right here and did nothing at all.
        val playback = playbackManager.state.value
        if (!needsPlaybackStart(playback.currentMediaId, playback.playerState, videoId)) return

        // Section 67 — a completed, non-expired local download is preferred
        // over a fresh network fetch unconditionally, not just when offline:
        // it's instant, uses no data, and the file was already checksum-
        // verified (Section 14) when it was downloaded.
        val currentVideo = (_uiState.value as? WatchUiState.Success)?.video
        val localDownload = downloadRepository.getUsableLocalDownload(videoId)
        val sourceResult = if (localDownload != null && currentVideo != null) {
            DataResult.Success(localDownload.toPlaybackSource(currentVideo))
        } else {
            videoRepository.getPlaybackSource(videoId)
        }

        when (sourceResult) {
            is DataResult.Error -> setPlaybackSourceError(sourceResult.error)
            is DataResult.Success -> {
                // Section 50 — the Autoplay setting decides whether it starts on its own.
                playbackManager.prepare(sourceResult.data, playWhenReady = settingsRepository.observeAutoplayEnabled().first())
                val savedProgress = historyRepository.getProgress(videoId)
                if (savedProgress != null &&
                    !savedProgress.isCompleted &&
                    savedProgress.fractionWatched < RESUME_COMPLETION_THRESHOLD
                ) {
                    playbackManager.seekTo(savedProgress.positionMillis)
                }
                setPlaybackSourceError(null)
            }
        }
    }

    private fun setPlaybackSourceError(error: DomainError?) {
        val current = _uiState.value as? WatchUiState.Success ?: return
        _uiState.value = current.copy(playbackSourceError = error)
    }

    private fun loadRelated() {
        viewModelScope.launch {
            when (val result = videoRepository.getRelatedVideos(videoId)) {
                is DataResult.Success -> {
                    val current = _uiState.value as? WatchUiState.Success ?: return@launch
                    _uiState.value = current.copy(relatedVideos = result.data)
                }
                // Section 8 — related videos are supplementary; a failure here never blocks watching the main video.
                is DataResult.Error -> Unit
            }
        }
    }

    /**
     * Section 17 — write on an interval while playing, and immediately the
     * moment playback pauses. [onCleared] no longer pauses the player on
     * navigating away (that was Phase 2's interim behavior, before the
     * mini-player existed) — see ARCHITECTURE.md's Phase 3 notes for why
     * that's now correct: this is in-app foreground navigation, not the OS
     * backgrounding the app, so nothing needs to stop.
     */
    private fun observePlaybackForProgressWrites() {
        playbackManager.state
            .map { it.isPlaying }
            .distinctUntilChanged()
            .onEach { isPlaying -> if (!isPlaying) writeProgressNow(viewModelScope) }
            .launchIn(viewModelScope)

        viewModelScope.launch {
            while (true) {
                delay(PROGRESS_WRITE_INTERVAL_MS)
                if (playbackManager.state.value.isPlaying) writeProgressNow(viewModelScope)
            }
        }
    }

    /**
     * Section 50 — autoplay next. Only the Watch screen that *owns* the video
     * that just ended may advance (see [autoplayNextId]): several Watch
     * ViewModels can sit on the back stack at once, all hearing the same
     * PlaybackEnded event from the one shared player. This is in-app,
     * foreground behavior — once the user leaves Watch and playback
     * continues in the mini-player, this ViewModel is gone, so nothing
     * advances from there.
     */
    private fun observePlaybackEnded() {
        playbackManager.events
            .filterIsInstance<PlayerEvent.PlaybackEnded>()
            .onEach {
                val related = (_uiState.value as? WatchUiState.Success)?.relatedVideos.orEmpty()
                val nextId = autoplayNextId(
                    autoplayNextEnabled = settingsRepository.observeAutoplayNextEnabled().first(),
                    endedMediaId = playbackManager.state.value.currentMediaId,
                    thisVideoId = videoId,
                    related = related,
                )
                if (nextId != null) _autoplayNext.emit(nextId)
            }
            .launchIn(viewModelScope)
    }

    private fun writeProgressNow(scope: CoroutineScope) {
        val state = playbackManager.state.value
        val mediaId = state.currentMediaId ?: return
        if (state.durationMs <= 0) return
        scope.launch { historyRepository.recordProgress(mediaId, state.positionMs, state.durationMs) }
    }

    /**
     * `viewModelScope` is already cancelled by the time this runs (AndroidX
     * closes it before calling `onCleared()`), so the final flush uses
     * [applicationScope] instead — see that scope's doc comment in
     * :core:common for why this is the one deliberate exception. Playback
     * itself is intentionally left running — see this class's other doc
     * comments on why Phase 3 no longer pauses here.
     */
    override fun onCleared() {
        pipSupport.release(this) // ownership-checked: a stale ViewModel can no longer switch PiP off for the active screen
        writeProgressNow(applicationScope)
    }
}

/**
 * Section 50 — pure so it can be tested without a player: only the screen that
 * owns the video that just ended may advance, only when the setting is on, and
 * only if there's something related (other than itself) to advance to.
 */
internal fun autoplayNextId(
    autoplayNextEnabled: Boolean,
    endedMediaId: String?,
    thisVideoId: String,
    related: List<Video>,
): String? =
    if (!autoplayNextEnabled || endedMediaId != thisVideoId) null else related.firstOrNull { it.id != thisVideoId }?.id

/**
 * Pure so it can be tested: a video needs (re)starting unless it is already the loaded media AND the
 * last attempt did not fail. The old check ignored the failure, so Retry was a no-op.
 */
internal fun needsPlaybackStart(currentMediaId: String?, playerState: PlayerState, videoId: String): Boolean =
    currentMediaId != videoId || playerState == PlayerState.ERROR
