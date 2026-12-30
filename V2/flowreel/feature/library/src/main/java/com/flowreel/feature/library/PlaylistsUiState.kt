package com.flowreel.feature.library

import com.flowreel.core.model.Playlist

sealed interface PlaylistsUiState {
    data object Loading : PlaylistsUiState

    /** Section 32 — anonymous mode is the default, so this is the normal state for someone who hasn't signed in, not an error. */
    data object SignedOut : PlaylistsUiState

    data class Success(val playlists: List<Playlist>) : PlaylistsUiState
}
