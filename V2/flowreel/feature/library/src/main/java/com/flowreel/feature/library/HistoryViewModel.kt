package com.flowreel.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowreel.core.data.repository.HistoryRepository
import com.flowreel.core.data.repository.VideoRepository
import com.flowreel.core.data.repository.WatchLaterRepository
import com.flowreel.core.data.util.resolveToVideos
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val historyRepository: HistoryRepository,
    private val videoRepository: VideoRepository,
    private val watchLaterRepository: WatchLaterRepository,
) : ViewModel() {

    val uiState: StateFlow<HistoryUiState> = historyRepository.observeHistory(limit = 200)
        .flatMapLatest { entries ->
            val lastPlayedById = entries.associate { it.videoId to it.lastPlayedAt }
            videoRepository.resolveToVideos(entries).map { videos ->
                // `videos` is already most-recent-first (resolveToVideos), so
                // groupBy naturally yields groups in that same chronological
                // order — no extra sort needed.
                val groups = videos
                    .groupBy { video -> groupLabelFor(lastPlayedById[video.id] ?: 0L) }
                    .map { (label, groupVideos) -> HistoryGroup(label, groupVideos) }
                HistoryUiState(groups = groups, isLoading = false)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    fun removeFromHistory(videoId: String) {
        viewModelScope.launch { historyRepository.removeFromHistory(videoId) }
    }

    fun clearHistory() {
        viewModelScope.launch { historyRepository.clearHistory() }
    }

    fun saveToWatchLater(videoId: String) {
        viewModelScope.launch { watchLaterRepository.add(videoId) }
    }
}
