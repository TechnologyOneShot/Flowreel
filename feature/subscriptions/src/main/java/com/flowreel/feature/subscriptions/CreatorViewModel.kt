package com.flowreel.feature.subscriptions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.data.repository.AuthRepository
import com.flowreel.core.data.repository.CreatorRepository
import com.flowreel.core.data.repository.WatchLaterRepository
import com.flowreel.core.model.Creator
import com.flowreel.core.model.Video
import com.flowreel.core.model.error.DomainError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Must match [com.flowreel.app.navigation.FlowreelDestination.Creator.ARG_CREATOR_ID] in the :app nav graph. */
private const val CREATOR_ID_ARG = "creatorId"

data class CreatorUiState(
    val creator: Creator? = null,
    val isLoading: Boolean = true,
    /** Only set when there's nothing cached to show instead — a cached creator beats an error screen. */
    val loadError: DomainError? = null,
    val isSignedIn: Boolean = false,
)

@HiltViewModel
class CreatorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val creatorRepository: CreatorRepository,
    private val watchLaterRepository: WatchLaterRepository,
    authRepository: AuthRepository,
) : ViewModel() {

    private val creatorId: String =
        checkNotNull(savedStateHandle[CREATOR_ID_ARG]) { "CreatorViewModel requires a $CREATOR_ID_ARG argument" }

    private data class LoadStatus(val isLoading: Boolean = true, val error: DomainError? = null)

    private val loadStatus = MutableStateFlow(LoadStatus())

    val uiState: StateFlow<CreatorUiState> = combine(
        creatorRepository.observeCreator(creatorId),
        authRepository.observeCurrentUser().map { it.isSignedIn },
        loadStatus,
    ) { creator, signedIn, status ->
        CreatorUiState(
            creator = creator,
            isLoading = status.isLoading && creator == null,
            loadError = if (creator == null) status.error else null,
            isSignedIn = signedIn,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CreatorUiState())

    val videos: Flow<PagingData<Video>> = creatorRepository.creatorVideosPaged(creatorId).cachedIn(viewModelScope)

    private val _actionError = MutableStateFlow<DomainError?>(null)

    /** Shown once as a dialog (e.g. a failed subscribe), then cleared via [dismissActionError]. */
    val actionError: StateFlow<DomainError?> = _actionError.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            loadStatus.value = LoadStatus(isLoading = true)
            val result = creatorRepository.getCreator(creatorId)
            loadStatus.value = LoadStatus(isLoading = false, error = (result as? DataResult.Error)?.error)
        }
    }

    /**
     * The button's state is the Room-backed [Creator.isSubscribed], which the
     * repository only flips after the server accepted the change — so a
     * failed request leaves the button exactly as it was and says why.
     */
    fun toggleSubscribe() {
        val creator = uiState.value.creator ?: return
        viewModelScope.launch {
            val result = creatorRepository.setSubscribed(creator.id, !creator.isSubscribed)
            if (result is DataResult.Error) _actionError.value = result.error
        }
    }

    fun saveToWatchLater(videoId: String) {
        viewModelScope.launch { watchLaterRepository.add(videoId) }
    }

    fun dismissActionError() {
        _actionError.value = null
    }
}
