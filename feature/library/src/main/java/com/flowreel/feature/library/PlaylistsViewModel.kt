package com.flowreel.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowreel.core.data.repository.AuthRepository
import com.flowreel.core.data.repository.PlaylistRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    authRepository: AuthRepository,
) : ViewModel() {

    val uiState: StateFlow<PlaylistsUiState> = authRepository.observeCurrentUser()
        .flatMapLatest { user ->
            if (!user.isSignedIn) {
                flowOf(PlaylistsUiState.SignedOut)
            } else {
                playlistRepository.observePlaylists(user.id).map { PlaylistsUiState.Success(it) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistsUiState.Loading)

    fun createPlaylist(title: String, description: String) {
        viewModelScope.launch { playlistRepository.createPlaylist(title, description) }
    }
}
