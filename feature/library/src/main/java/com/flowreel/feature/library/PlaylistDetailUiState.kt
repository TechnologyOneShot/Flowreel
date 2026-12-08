package com.flowreel.feature.library

import com.flowreel.core.model.Playlist
import com.flowreel.core.model.PlaylistItem

sealed interface PlaylistDetailUiState {
    data object Loading : PlaylistDetailUiState
    data class Success(val playlist: Playlist, val items: List<PlaylistItem>) : PlaylistDetailUiState
    data object NotFound : PlaylistDetailUiState
}
