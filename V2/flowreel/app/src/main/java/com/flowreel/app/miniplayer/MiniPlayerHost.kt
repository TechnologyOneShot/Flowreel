package com.flowreel.app.miniplayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import com.flowreel.core.ui.component.MiniPlayer

/**
 * Renders nothing when there's no current media — the only place that
 * decision is made; [com.flowreel.core.ui.component.MiniPlayer] itself
 * stays a pure, always-visible presentational component (Section 46).
 */
@Composable
fun MiniPlayerHost(onExpand: (String) -> Unit) {
    val viewModel: MiniPlayerViewModel = hiltViewModel()
    val uiState by viewModel.uiState.collectAsState()
    val video = uiState.video

    if (video != null) {
        MiniPlayer(
            title = video.title,
            creatorName = video.creatorName,
            thumbnailUrl = video.thumbnailUrl,
            isPlaying = uiState.isPlaying,
            progressFraction = uiState.progressFraction,
            onClick = { onExpand(video.id) },
            onPlayPauseClick = viewModel::togglePlayPause,
            onCloseClick = viewModel::close,
        )
    }
}
