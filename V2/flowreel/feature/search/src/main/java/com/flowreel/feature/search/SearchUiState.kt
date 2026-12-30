package com.flowreel.feature.search

/** The paged results themselves are a separate `Flow<PagingData<Video>>` — see HomeUiState's comment for why. */
data class SearchUiState(
    val query: String = "",
    val isSearchSubmitted: Boolean = false,
    val suggestions: List<String> = emptyList(),
    val recentSearches: List<String> = emptyList(),
)
