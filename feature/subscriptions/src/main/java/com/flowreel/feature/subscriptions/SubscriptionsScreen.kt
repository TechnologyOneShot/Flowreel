package com.flowreel.feature.subscriptions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.flowreel.core.ui.component.CreatorAvatar
import com.flowreel.core.ui.component.EmptyState
import com.flowreel.core.ui.component.ErrorState
import com.flowreel.core.ui.component.VideoCard
import com.flowreel.core.ui.component.VideoCardSkeleton
import com.flowreel.core.ui.util.formatCompactCount

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen(
    onVideoClick: (String) -> Unit,
    onCreatorClick: (String) -> Unit,
    onSignInClick: () -> Unit,
    viewModel: SubscriptionsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val feedItems = viewModel.feed.collectAsLazyPagingItems()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(topBar = { TopAppBar(title = { Text("Following") }) }) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (val state = uiState) {
                SubscriptionsUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                SubscriptionsUiState.SignedOut -> EmptyState(
                    title = "Sign in to follow creators",
                    message = "Following is tied to your account. You can sign in from the Profile tab.",
                    actionLabel = "Go to Profile",
                    onAction = onSignInClick,
                )
                is SubscriptionsUiState.SignedIn -> {
                    TabRow(selectedTabIndex = selectedTab) {
                        Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Latest") })
                        Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Channels") })
                    }
                    if (selectedTab == 0) {
                        LatestFeed(feedItems, onVideoClick, viewModel::saveToWatchLater)
                    } else {
                        Channels(state.channels, onCreatorClick)
                    }
                }
            }
        }
    }
}

@Composable
private fun LatestFeed(
    items: LazyPagingItems<Video>,
    onVideoClick: (String) -> Unit,
    onSaveToWatchLater: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = Spacing.spacing12),
        verticalArrangement = Arrangement.spacedBy(Spacing.spacing16),
    ) {
        when (val refresh = items.loadState.refresh) {
            is LoadState.Loading -> items(4) { VideoCardSkeleton(modifier = Modifier.padding(horizontal = Spacing.spacing16)) }
            is LoadState.Error -> item(key = "feed_error") {
                ErrorState(
                    error = refresh.error.toDomainError(),
                    onRetry = { items.retry() },
                    modifier = Modifier.fillMaxWidth().padding(Spacing.spacing24),
                )
            }
            is LoadState.NotLoading -> if (items.itemCount == 0) {
                item(key = "feed_empty") {
                    EmptyState(
                        title = "No new videos",
                        message = "Uploads from creators you follow will show up here.",
                        modifier = Modifier.fillMaxWidth().padding(Spacing.spacing24),
                    )
                }
            }
        }

        items(count = items.itemCount, key = items.itemKey { it.id }) { index ->
            items[index]?.let { video ->
                VideoCard(
                    video = video,
                    onClick = { onVideoClick(video.id) },
                    onSaveToWatchLater = { onSaveToWatchLater(video.id) },
                    modifier = Modifier.padding(horizontal = Spacing.spacing16),
                )
            }
        }

        if (items.loadState.append is LoadState.Loading) {
            item(key = "feed_append") { VideoCardSkeleton(modifier = Modifier.padding(horizontal = Spacing.spacing16)) }
        }
    }
}

@Composable
private fun Channels(channels: List<Creator>, onCreatorClick: (String) -> Unit) {
    if (channels.isEmpty()) {
        EmptyState(
            title = "You're not following anyone yet",
            message = "Follow a creator from their channel page or from any video you watch.",
        )
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = Spacing.spacing8)) {
        items(channels, key = { it.id }) { creator ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onCreatorClick(creator.id) }
                    .padding(horizontal = Spacing.spacing16, vertical = Spacing.spacing12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CreatorAvatar(imageUrl = creator.avatarUrl, contentDescription = creator.name, size = 48.dp)
                Column(modifier = Modifier.padding(start = Spacing.spacing16)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(creator.name, style = MaterialTheme.typography.titleMedium)
                        if (creator.verified) {
                            Icon(
                                Icons.Filled.Verified,
                                contentDescription = "Verified",
                                modifier = Modifier.padding(start = Spacing.spacing4),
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
        }
    }
}
