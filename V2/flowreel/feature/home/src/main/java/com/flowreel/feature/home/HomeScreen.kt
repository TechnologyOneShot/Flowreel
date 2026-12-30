package com.flowreel.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.flowreel.core.data.util.toDomainError
import com.flowreel.core.designsystem.theme.Spacing
import com.flowreel.core.model.Video
import com.flowreel.core.model.VideoCategory
import com.flowreel.core.ui.component.EmptyState
import com.flowreel.core.ui.component.ErrorState
import com.flowreel.core.ui.component.OfflineBanner
import com.flowreel.core.ui.component.TopicChip
import com.flowreel.core.ui.component.VideoCard
import com.flowreel.core.ui.component.DemoBanner
import com.flowreel.core.ui.component.VideoCardSkeleton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onVideoClick: (String) -> Unit,
    onSearchClick: () -> Unit,
    onProfileClick: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val feedItems = viewModel.feed.collectAsLazyPagingItems()

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Flowreel") },
                navigationIcon = {
                    IconButton(onClick = onProfileClick) {
                        Icon(Icons.Filled.AccountCircle, contentDescription = "Profile")
                    }
                },
                actions = {
                    IconButton(onClick = onSearchClick) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (viewModel.isDemoMode) {
                DemoBanner(openContent = viewModel.isOpenContent)
            }
            if (uiState.isOffline) {
                OfflineBanner()
            }

            PullToRefreshBox(
                isRefreshing = feedItems.loadState.refresh is LoadState.Loading,
                onRefresh = { feedItems.refresh() },
                modifier = Modifier.fillMaxSize(),
            ) {
                HomeFeedContent(
                    uiState = uiState,
                    feedItems = feedItems,
                    onCategoryClick = viewModel::selectCategory,
                    onVideoClick = onVideoClick,
                    onSaveToWatchLater = viewModel::saveToWatchLater,
                )
            }
        }
    }
}

/**
 * Section 6/64 — a single LazyColumn holds chips, the Continue Watching row,
 * AND the paged feed, each with a stable key (Rule 38), so scroll position
 * and item identity survive recomposition as one coherent list rather than
 * as several independently-scrolling widgets stacked on top of each other.
 */
@Composable
private fun HomeFeedContent(
    uiState: HomeUiState,
    feedItems: LazyPagingItems<Video>,
    onCategoryClick: (VideoCategory?) -> Unit,
    onVideoClick: (String) -> Unit,
    onSaveToWatchLater: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = Spacing.spacing12),
        verticalArrangement = Arrangement.spacedBy(Spacing.spacing16),
    ) {
        item(key = "topic_chips") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.spacing8),
                contentPadding = PaddingValues(horizontal = Spacing.spacing16),
            ) {
                items(uiState.categories, key = { it.name }) { category ->
                    TopicChip(
                        label = category.name.lowercase().replaceFirstChar { it.uppercase() },
                        selected = uiState.selectedCategory == category,
                        onClick = { onCategoryClick(category) },
                    )
                }
            }
        }

        if (uiState.continueWatching.isNotEmpty()) {
            item(key = "continue_watching_header") {
                Text(
                    text = "Continue watching",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = Spacing.spacing16),
                )
            }
            item(key = "continue_watching_row") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.spacing12),
                    contentPadding = PaddingValues(horizontal = Spacing.spacing16),
                ) {
                    items(uiState.continueWatching, key = { it.id }) { video ->
                        VideoCard(
                            video = video,
                            onClick = { onVideoClick(video.id) },
                            onSaveToWatchLater = { onSaveToWatchLater(video.id) },
                            modifier = Modifier.width(240.dp),
                        )
                    }
                }
            }
        }

        when (val refreshState = feedItems.loadState.refresh) {
            is LoadState.Loading -> {
                items(6) {
                    VideoCardSkeleton(modifier = Modifier.padding(horizontal = Spacing.spacing16))
                }
            }
            is LoadState.Error -> {
                item(key = "feed_error") {
                    ErrorState(
                        error = refreshState.error.toDomainError(),
                        onRetry = { feedItems.retry() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.spacing24),
                    )
                }
            }
            is LoadState.NotLoading -> {
                if (feedItems.itemCount == 0) {
                    item(key = "feed_empty") {
                        EmptyState(
                            title = "Nothing here yet",
                            message = "Check back soon for new videos.",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Spacing.spacing24),
                        )
                    }
                }
            }
        }

        items(
            count = feedItems.itemCount,
            key = feedItems.itemKey { it.id },
        ) { index ->
            val video = feedItems[index]
            if (video != null) {
                VideoCard(
                    video = video,
                    onClick = { onVideoClick(video.id) },
                    onSaveToWatchLater = { onSaveToWatchLater(video.id) },
                    modifier = Modifier.padding(horizontal = Spacing.spacing16),
                )
            } else {
                // Paging's placeholder slot (enablePlaceholders = false means
                // this should never actually happen — kept as a safe no-op
                // rather than a crash if that config ever changes).
                Box(modifier = Modifier.fillMaxWidth())
            }
        }

        if (feedItems.loadState.append is LoadState.Loading) {
            item(key = "append_loading") {
                VideoCardSkeleton(modifier = Modifier.padding(horizontal = Spacing.spacing16))
            }
        }
    }
}
