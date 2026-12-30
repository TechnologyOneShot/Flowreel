package com.flowreel.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowreel.core.data.repository.PlaylistRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.model.error.DomainError
import javax.inject.Inject

/** Must match [com.flowreel.app.navigation.FlowreelDestination.Playlist.ARG_PLAYLIST_ID] in the :app nav graph. */
private const val PLAYLIST_ID_ARG = "playlistId"

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playlistRepository: PlaylistRepository,
) : ViewModel() {

    private val playlistId: String =
        checkNotNull(savedStateHandle[PLAYLIST_ID_ARG]) { "PlaylistDetailViewModel requires a $PLAYLIST_ID_ARG argument" }

    val uiState: StateFlow<PlaylistDetailUiState> = combine(
        playlistRepository.observePlaylist(playlistId),
        playlistRepository.observePlaylistItems(playlistId),
    ) { playlist, items ->
        if (playlist == null) PlaylistDetailUiState.NotFound else PlaylistDetailUiState.Success(playlist, items)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistDetailUiState.Loading)

    private val _deleted = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Fires once the server has deleted the playlist; the screen leaves itself. */
    val deleted: SharedFlow<Unit> = _deleted.asSharedFlow()

    private val _error = MutableStateFlow<DomainError?>(null)
    val error: StateFlow<DomainError?> = _error.asStateFlow()

    fun deletePlaylist() {
        viewModelScope.launch {
            when (val result = playlistRepository.deletePlaylist(playlistId)) {
                is DataResult.Success -> _deleted.emit(Unit)
                is DataResult.Error -> _error.value = result.error
            }
        }
    }

    fun dismissError() {
        _error.value = null
    }
}
