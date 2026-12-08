package com.flowreel.feature.subscriptions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Verified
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.flowreel.core.data.util.toDomainError
import com.flowreel.core.designsystem.theme.Spacing
import com.flowreel.core.model.Creator
import com.flowreel.core.model.Video
import com.flowreel.core.model.error.DomainError
import com.flowreel.core.ui.component.CreatorAvatar
import com.flowreel.core.ui.component.EmptyState
import com.flowreel.core.ui.component.ErrorState
import com.flowreel.core.ui.component.SubscribeButton
import com.flowreel.core.ui.component.VideoCard
import com.flowreel.core.ui.component.VideoCardSkeleton
import com.flowreel.core.ui.component.VideoThumbnail
import com.flowreel.core.ui.util.formatCompactCount
import com.flowreel.core.ui.util.toUserMessage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatorScreen(
    onVideoClick: (String) -> Unit,
    onBackClick: () -> Unit,
    onSignInClick: () -> Unit,
    viewModel: CreatorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val actionError by viewModel.actionError.collectAsState()
    val videos = viewModel.videos.collectAsLazyPagingItems()
    // Local copies: `state` is a delegated property, so its fields can't be smart-cast.
    val creator = state.creator
    val loadError = state.loadError

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(creator?.name.orEmpty()) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
        when {
            creator != null -> CreatorContent(
                creator = creator,
                videos = videos,
                onVideoClick = onVideoClick,
                onSaveToWatchLater = viewModel::saveToWatchLater,
                // Section 32 — tapping Subscribe while signed out takes you to
                // sign in; it never silently does nothing.
                onSubscribeClick = { if (state.isSignedIn) viewModel.toggleSubscribe() else onSignInClick() },
                modifier = contentModifier,
            )
            loadError != null -> ErrorState(error = loadError, onRetry = viewModel::refresh, modifier = contentModifier)
            else -> Box(contentModifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }

    actionError?.let { error ->
        AlertDialog(
            onDismissRequest = viewModel::dismissActionError,
            title = { Text("Couldn't update") },
            text = { Text(error.toUserMessage()) },
            confirmButton = { TextButton(onClick = viewModel::dismissActionError) { Text("OK") } },
        )
    }
}

@Composable
private fun CreatorContent(
    creator: Creator,
    videos: LazyPagingItems<Video>,
    onVideoClick: (String) -> Unit,
    onSaveToWatchLater: (String) -> Unit,
    onSubscribeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(bottom = Spacing.spacing16),
        verticalArrangement = Arrangement.spacedBy(Spacing.spacing16),
    ) {
        item(key = "header") { CreatorHeader(creator, onSubscribeClick) }

        when (val refresh = videos.loadState.refresh) {
            is LoadState.Loading -> items(3) { VideoCardSkeleton(modifier = Modifier.padding(horizontal = Spacing.spacing16)) }
            is LoadState.Error -> item(key = "videos_error") {
                ErrorState(
                    error = refresh.error.toDomainError(),
                    onRetry = { videos.retry() },
                    modifier = Modifier.fillMaxWidth().padding(Spacing.spacing24),
                )
            }
            is LoadState.NotLoading -> if (videos.itemCount == 0) {
                item(key = "videos_empty") {
                    EmptyState(
                        title = "No videos yet",
                        message = "${creator.name} hasn't uploaded anything.",
                        modifier = Modifier.fillMaxWidth().padding(Spacing.spacing24),
                    )
                }
            }
        }

        items(count = videos.itemCount, key = videos.itemKey { it.id }) { index ->
            videos[index]?.let { video ->
                VideoCard(
                    video = video,
                    onClick = { onVideoClick(video.id) },
                    onSaveToWatchLater = { onSaveToWatchLater(video.id) },
                    modifier = Modifier.padding(horizontal = Spacing.spacing16),
                )
            }
        }

        if (videos.loadState.append is LoadState.Loading) {
            item(key = "videos_append") { VideoCardSkeleton(modifier = Modifier.padding(horizontal = Spacing.spacing16)) }
        }
    }
}

@Composable
private fun CreatorHeader(creator: Creator, onSubscribeClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        creator.bannerUrl?.takeIf { it.isNotBlank() }?.let { banner ->
            VideoThumbnail(
                imageUrl = banner,
                contentDescription = null,
                modifier = Modifier.padding(horizontal = Spacing.spacing16),
            )
            Spacer(Modifier.height(Spacing.spacing12))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.spacing16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CreatorAvatar(imageUrl = creator.avatarUrl, contentDescription = creator.name, size = 72.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.spacing16),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(creator.name, style = MaterialTheme.typography.titleLarge)
                    if (creator.verified) {
                        Icon(
                            Icons.Filled.Verified,
                            contentDescription = "Verified",
                            modifier = Modifier.padding(start = Spacing.spacing8),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text(
                    "${formatCompactCount(creator.subscriberCount)} subscribers",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (creator.description.isNotBlank()) {
            Text(
                text = creator.description,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = Spacing.spacing16, vertical = Spacing.spacing12),
            )
        }
        SubscribeButton(
            isSubscribed = creator.isSubscribed,
            onClick = onSubscribeClick,
            modifier = Modifier.padding(horizontal = Spacing.spacing16),
        )
    }
}
