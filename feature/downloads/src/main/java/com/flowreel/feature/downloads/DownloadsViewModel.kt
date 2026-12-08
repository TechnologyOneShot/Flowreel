package com.flowreel.feature.downloads

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.data.repository.DownloadRepository
import com.flowreel.core.data.repository.SettingsRepository
import com.flowreel.core.model.error.DomainError
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloadRepository: DownloadRepository,
    private val settingsRepository: SettingsRepository,
    // The *application* context (Rule 6 — never an Activity), only used to
    // ask the filesystem how much free space the downloads volume has.
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val _error = MutableStateFlow<DomainError?>(null)

    /** Shown once as a dialog, then cleared via [dismissError] (Section 29). */
    val error: StateFlow<DomainError?> = _error.asStateFlow()

    val uiState: StateFlow<DownloadsUiState> = combine(
        downloadRepository.observeDownloads(),
        downloadRepository.observeTotalStorageUsedBytes(),
        settingsRepository.observeWifiOnlyDownloads(),
    ) { downloads, usedBytes, wifiOnly ->
        DownloadsUiState(
            downloads = downloads,
            totalUsedBytes = usedBytes,
            // Re-read whenever the list changes, so free space tracks
            // downloads completing and being deleted.
            availableBytes = availableStorageBytes(),
            wifiOnly = wifiOnly,
            isLoading = false,
        )
    }
        .flowOn(dispatchers.io) // usableSpace is a filesystem call
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloadsUiState())

    internal fun perform(downloadId: String, action: DownloadAction) {
        viewModelScope.launch {
            val result = when (action) {
                DownloadAction.PAUSE -> downloadRepository.pause(downloadId)
                // RETRY is resume(): it re-authorizes with the backend and
                // re-enqueues, which is exactly what a failed or expired
                // download needs (Section 54 — signed URLs are short-lived).
                DownloadAction.RESUME, DownloadAction.RETRY -> downloadRepository.resume(downloadId)
                DownloadAction.CANCEL -> downloadRepository.cancel(downloadId)
                DownloadAction.DELETE -> downloadRepository.delete(downloadId)
            }
            if (result is DataResult.Error) _error.value = result.error
        }
    }

    /** Takes effect for newly requested and resumed downloads — WorkManager constraints are fixed when work is enqueued, not live. */
    fun setWifiOnly(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setWifiOnlyDownloads(enabled) }
    }

    fun dismissError() {
        _error.value = null
    }

    private fun availableStorageBytes(): Long =
        (context.getExternalFilesDir(null) ?: context.filesDir).usableSpace
}
