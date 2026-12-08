package com.flowreel.feature.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import com.flowreel.core.designsystem.theme.Spacing
import com.flowreel.core.ui.component.EmptyState
import com.flowreel.core.ui.component.VideoCard
import com.flowreel.core.ui.util.toUserMessage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    onVideoClick: (String) -> Unit,
    onBackClick: () -> Unit,
    viewModel: PlaylistDetailViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val error by viewModel.error.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.deleted.collect { onBackClick() } }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete playlist?") },
            text = { Text("The playlist is removed from your account. The videos in it are not deleted.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deletePlaylist()
                        confirmDelete = false
                    },
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    error?.let { currentError ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text("Couldn't delete") },
            text = { Text(currentError.toUserMessage()) },
            confirmButton = { TextButton(onClick = viewModel::dismissError) { Text("OK") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text((uiState as? PlaylistDetailUiState.Success)?.playlist?.title ?: "Playlist")
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (uiState is PlaylistDetailUiState.Success) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete playlist")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        when (val state = uiState) {
            is PlaylistDetailUiState.Loading -> {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            is PlaylistDetailUiState.NotFound -> {
                EmptyState(
                    title = "Playlist not found",
                    message = "It may have been deleted.",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
            is PlaylistDetailUiState.Success -> {
                if (state.items.isEmpty()) {
                    EmptyState(
                        title = "This playlist is empty",
                        message = "Add videos to it from their \u22ee menu.",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentPadding = PaddingValues(vertical = Spacing.spacing12),
                    ) {
                        if (state.playlist.description.isNotBlank()) {
                            item(key = "description") {
                                Text(
                                    text = state.playlist.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = Spacing.spacing16, vertical = Spacing.spacing8),
                                )
                            }
                        }
                        items(state.items, key = { it.video.id }) { item ->
                            VideoCard(
                                video = item.video,
                                onClick = { onVideoClick(item.video.id) },
                                onSaveToWatchLater = {},
                                modifier = Modifier.padding(horizontal = Spacing.spacing16, vertical = Spacing.spacing8),
                            )
                        }
                    }
                }
            }
        }
    }
}
