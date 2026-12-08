package com.flowreel.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowreel.core.data.repository.WatchLaterRepository
import com.flowreel.core.model.Video
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class WatchLaterViewModel @Inject constructor(
    private val watchLaterRepository: WatchLaterRepository,
) : ViewModel() {

    val videos: StateFlow<List<Video>> = watchLaterRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun remove(videoId: String) {
        viewModelScope.launch { watchLaterRepository.remove(videoId) }
    }
}
