package com.flowreel.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.flowreel.core.common.network.NetworkMonitor
import com.flowreel.core.common.network.NetworkStatus
import com.flowreel.core.data.repository.HistoryRepository
import com.flowreel.core.data.repository.VideoRepository
import com.flowreel.core.data.repository.WatchLaterRepository
import com.flowreel.core.data.util.resolveToVideos
import com.flowreel.core.model.Video
import com.flowreel.core.model.VideoCategory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val videoRepository: VideoRepository,
    private val historyRepository: HistoryRepository,
    private val watchLaterRepository: WatchLaterRepository,
    networkMonitor: NetworkMonitor,
    @Named("demoMode") val isDemoMode: Boolean,
    @Named("openContent") val isOpenContent: Boolean,
) : ViewModel() {

    private val selectedCategory = MutableStateFlow<VideoCategory?>(null)

    private val continueWatching: StateFlow<List<Video>> = historyRepository.observeContinueWatching(limit = 10)
        .flatMapLatest { entries -> videoRepository.resolveToVideos(entries) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val isOffline: StateFlow<Boolean> = networkMonitor.observe()
        .map { it == NetworkStatus.OFFLINE }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val uiState: StateFlow<HomeUiState> = combine(
        selectedCategory,
        continueWatching,
        isOffline,
    ) { category, continueWatchingList, offline ->
        HomeUiState(
            selectedCategory = category,
            continueWatching = continueWatchingList,
            isOffline = offline,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    /**
     * `cachedIn(viewModelScope)` (Section 35) is what makes the feed survive
     * a Watch-screen round trip without re-fetching page one. The Pager is
     * recreated whenever [selectedCategory] changes — switching topic chips
     * is a real "load this other feed" action, not a filter over data
     * already in memory — but the SAME cached Flow instance is what Home's
     * `collectAsLazyPagingItems()` call re-subscribes to across recompositions.
     */
    val feed: Flow<PagingData<Video>> = selectedCategory
        .flatMapLatest { category -> videoRepository.getHomeFeedPager(category) }
        .cachedIn(viewModelScope)

    fun selectCategory(category: VideoCategory?) {
        selectedCategory.update { current -> if (current == category) null else category }
    }

    fun saveToWatchLater(videoId: String) {
        viewModelScope.launch { watchLaterRepository.add(videoId) }
    }
}
