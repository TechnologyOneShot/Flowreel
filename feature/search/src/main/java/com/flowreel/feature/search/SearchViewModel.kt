package com.flowreel.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.data.repository.SearchRepository
import com.flowreel.core.data.repository.WatchLaterRepository
import com.flowreel.core.model.Video
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Section 7 — debouncing and cancelling obsolete requests both fall out of
 * `debounce()` + `flatMapLatest`: a new keystroke automatically cancels
 * whatever suggestion/search call was still in flight for the previous one.
 * The repository itself is never asked to debounce anything (see
 * SearchRepository's doc comment) — that policy lives entirely here.
 */
@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchRepository: SearchRepository,
    private val watchLaterRepository: WatchLaterRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val submittedQuery = MutableStateFlow<String?>(null)

    private val suggestions: StateFlow<List<String>> = query
        .debounce(300L)
        .distinctUntilChanged()
        .flatMapLatest { currentQuery ->
            if (currentQuery.isBlank()) {
                flowOf(emptyList())
            } else {
                flow {
                    when (val result = searchRepository.getSuggestions(currentQuery)) {
                        is DataResult.Success -> emit(result.data)
                        is DataResult.Error -> emit(emptyList())
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val recentSearches: StateFlow<List<String>> = searchRepository.observeRecentSearches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val uiState: StateFlow<SearchUiState> = combine(
        query, submittedQuery, suggestions, recentSearches,
    ) { currentQuery, submitted, suggestionList, recent ->
        SearchUiState(
            query = currentQuery,
            isSearchSubmitted = submitted != null,
            suggestions = suggestionList,
            recentSearches = recent,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    val results: Flow<PagingData<Video>> = submittedQuery
        .flatMapLatest { submitted ->
            if (submitted.isNullOrBlank()) flowOf(PagingData.empty()) else searchRepository.searchPaged(submitted)
        }
        .cachedIn(viewModelScope)

    fun onQueryChange(newQuery: String) {
        query.value = newQuery
        if (newQuery.isBlank()) submittedQuery.value = null
    }

    fun onSearchSubmit() {
        val trimmed = query.value.trim()
        if (trimmed.isEmpty()) return
        submittedQuery.value = trimmed
        viewModelScope.launch { searchRepository.recordSearch(trimmed) }
    }

    fun onSuggestionClick(suggestion: String) {
        query.value = suggestion
        onSearchSubmit()
    }

    fun onRecentSearchClick(recent: String) {
        query.value = recent
        onSearchSubmit()
    }

    fun onDeleteRecentSearch(recent: String) {
        viewModelScope.launch { searchRepository.deleteRecentSearch(recent) }
    }

    fun onClearRecentSearches() {
        viewModelScope.launch { searchRepository.clearRecentSearches() }
    }

    fun onClearQuery() {
        query.value = ""
        submittedQuery.value = null
    }

    fun saveToWatchLater(videoId: String) {
        viewModelScope.launch { watchLaterRepository.add(videoId) }
    }
}
