package com.flowreel.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.flowreel.core.data.util.toDomainError
import com.flowreel.core.designsystem.theme.Spacing
import com.flowreel.core.model.Video
import com.flowreel.core.ui.component.EmptyState
import com.flowreel.core.ui.component.ErrorState
import com.flowreel.core.ui.component.VideoCard
import com.flowreel.core.ui.component.VideoCardSkeleton

@Composable
fun SearchScreen(
    onVideoClick: (String) -> Unit,
    onBackClick: () -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val results = viewModel.results.collectAsLazyPagingItems()
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Scaffold(
        topBar = {
            SearchTopBar(
                query = uiState.query,
                onQueryChange = viewModel::onQueryChange,
                onSubmit = viewModel::onSearchSubmit,
                onClear = viewModel::onClearQuery,
                onBackClick = onBackClick,
                focusRequester = focusRequester,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!uiState.isSearchSubmitted) {
                SearchSuggestionsList(
                    uiState = uiState,
                    onSuggestionClick = viewModel::onSuggestionClick,
                    onRecentClick = viewModel::onRecentSearchClick,
                    onDeleteRecent = viewModel::onDeleteRecentSearch,
                    onClearRecent = viewModel::onClearRecentSearches,
                )
            } else {
                SearchResultsList(
                    results = results,
                    onVideoClick = onVideoClick,
                    onSaveToWatchLater = viewModel::saveToWatchLater,
                )
            }
        }
    }
}

@Composable
private fun SearchTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onBackClick: () -> Unit,
    focusRequester: FocusRequester,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.spacing8, vertical = Spacing.spacing8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBackClick) {
            Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
        }
        // Section 7 — voice-search extension point: a mic IconButton would
        // go here, wired to SpeechRecognizer, feeding its result into
        // onQueryChange. Not implemented in Phase 2; the search pipeline
        // downstream of a query string is already provider-agnostic.
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester),
            placeholder = { Text("Search Flowreel") },
            singleLine = true,
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    onSubmit()
                    keyboardController?.hide()
                },
            ),
            colors = TextFieldDefaults.colors(
                unfocusedIndicatorColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun SearchSuggestionsList(
    uiState: SearchUiState,
    onSuggestionClick: (String) -> Unit,
    onRecentClick: (String) -> Unit,
    onDeleteRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        if (uiState.query.isBlank() && uiState.recentSearches.isNotEmpty()) {
            item(key = "recent_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.spacing16, vertical = Spacing.spacing8),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Recent searches", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onClearRecent) { Text("Clear all") }
                }
            }
            items(uiState.recentSearches, key = { "recent_$it" }) { recent ->
                ListItem(
                    headlineContent = { Text(recent) },
                    leadingContent = { Icon(Icons.Filled.History, contentDescription = null) },
                    trailingContent = {
                        IconButton(onClick = { onDeleteRecent(recent) }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Remove from recent searches")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onRecentClick(recent) },
                )
            }
        }

        if (uiState.query.isNotBlank()) {
            items(uiState.suggestions, key = { "suggestion_$it" }) { suggestion ->
                ListItem(
                    headlineContent = { Text(suggestion) },
                    leadingContent = { Icon(Icons.Filled.Search, contentDescription = null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSuggestionClick(suggestion) },
                )
            }
        }
    }
}

@Composable
private fun SearchResultsList(
    results: LazyPagingItems<Video>,
    onVideoClick: (String) -> Unit,
    onSaveToWatchLater: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = Spacing.spacing12),
        verticalArrangement = Arrangement.spacedBy(Spacing.spacing16),
    ) {
        when (val refresh = results.loadState.refresh) {
            is LoadState.Loading -> {
                items(6) { VideoCardSkeleton(modifier = Modifier.padding(horizontal = Spacing.spacing16)) }
            }
            is LoadState.Error -> {
                item(key = "search_error") {
                    ErrorState(
                        error = refresh.error.toDomainError(),
                        onRetry = { results.retry() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.spacing24),
                    )
                }
            }
            is LoadState.NotLoading -> {
                if (results.itemCount == 0) {
                    item(key = "search_empty") {
                        EmptyState(
                            title = "No results",
                            message = "Try different keywords.",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Spacing.spacing24),
                        )
                    }
                }
            }
        }

        items(count = results.itemCount, key = results.itemKey { it.id }) { index ->
            val video = results[index]
            if (video != null) {
                VideoCard(
                    video = video,
                    onClick = { onVideoClick(video.id) },
                    onSaveToWatchLater = { onSaveToWatchLater(video.id) },
                    modifier = Modifier.padding(horizontal = Spacing.spacing16),
                )
            }
        }

        if (results.loadState.append is LoadState.Loading) {
            item(key = "search_append_loading") {
                VideoCardSkeleton(modifier = Modifier.padding(horizontal = Spacing.spacing16))
            }
        }
    }
}
