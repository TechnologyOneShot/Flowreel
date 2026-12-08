package com.flowreel.feature.subscriptions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.flowreel.core.data.repository.AuthRepository
import com.flowreel.core.data.repository.CreatorRepository
import com.flowreel.core.data.repository.WatchLaterRepository
import com.flowreel.core.model.Creator
import com.flowreel.core.model.Video
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SubscriptionsUiState {
    data object Loading : SubscriptionsUiState

    /** Section 32 — following someone is an account feature; signed-out is a normal state, not an error. */
    data object SignedOut : SubscriptionsUiState

    data class SignedIn(val channels: List<Creator>) : SubscriptionsUiState
}

@HiltViewModel
class SubscriptionsViewModel @Inject constructor(
    authRepository: AuthRepository,
    private val creatorRepository: CreatorRepository,
    private val watchLaterRepository: WatchLaterRepository,
) : ViewModel() {

    private val isSignedIn: Flow<Boolean> =
        authRepository.observeCurrentUser().map { it.isSignedIn }.distinctUntilChanged()

    val uiState: StateFlow<SubscriptionsUiState> = isSignedIn
        .flatMapLatest<Boolean, SubscriptionsUiState> { signedIn ->
            if (signedIn) {
                creatorRepository.observeSubscriptions().map<List<Creator>, SubscriptionsUiState> { SubscriptionsUiState.SignedIn(it) }
            } else {
                flowOf(SubscriptionsUiState.SignedOut)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubscriptionsUiState.Loading)

    /**
     * Gated on sign-in *here*, not in the screen: a signed-out collector gets
     * an empty page and the repository's request is never made — otherwise
     * merely opening the tab anonymously would fire a doomed authenticated
     * call, 401 it, and trigger a pointless token-refresh attempt.
     */
    val feed: Flow<PagingData<Video>> = isSignedIn
        .flatMapLatest { signedIn ->
            if (signedIn) creatorRepository.subscriptionFeedPaged() else flowOf(PagingData.empty<Video>())
        }
        .cachedIn(viewModelScope)

    fun saveToWatchLater(videoId: String) {
        viewModelScope.launch { watchLaterRepository.add(videoId) }
    }
}
