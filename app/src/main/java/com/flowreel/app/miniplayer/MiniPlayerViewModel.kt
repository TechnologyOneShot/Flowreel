package com.flowreel.app.miniplayer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowreel.core.data.repository.VideoRepository
import com.flowreel.core.model.Video
import com.flowreel.core.player.PlaybackManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class MiniPlayerUiState(
    val video: Video? = null,
    val isPlaying: Boolean = false,
    val progressFraction: Float = 0f,
)

/**
 * App-shell scoped (Section 9/34/35) — lives outside the NavHost's
 * destination graph in [com.flowreel.app.navigation.FlowreelNavHost], so
 * `hiltViewModel()` resolves it against the Activity, not a nav back stack
 * entry: it survives every navigation instead of being recreated per screen.
 */
@HiltViewModel
class MiniPlayerViewModel @Inject constructor(
    private val playbackManager: PlaybackManager,
    videoRepository: VideoRepository,
) : ViewModel() {

    val uiState: StateFlow<MiniPlayerUiState> = playbackManager.state
        .map { it.currentMediaId }
        .distinctUntilChanged()
        .flatMapLatest { mediaId -> if (mediaId == null) flowOf(null) else videoRepository.observeVideo(mediaId) }
        .combine(playbackManager.state) { video, playback ->
            MiniPlayerUiState(
                video = video,
                isPlaying = playback.isPlaying,
                progressFraction = if (playback.durationMs > 0) playback.positionMs.toFloat() / playback.durationMs else 0f,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MiniPlayerUiState())

    fun togglePlayPause() {
        if (playbackManager.state.value.isPlaying) playbackManager.pause() else playbackManager.play()
    }

    fun close() = playbackManager.stop()
}
