package com.flowreel.feature.settings

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowreel.core.common.config.BackendConfig
import com.flowreel.core.data.repository.HistoryRepository
import com.flowreel.core.data.repository.SearchRepository
import com.flowreel.core.data.repository.SettingsRepository
import com.flowreel.core.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val historyRepository: HistoryRepository,
    private val searchRepository: SearchRepository,
    // The *application* context (Rule 6) — only used to read this app's version name.
    @ApplicationContext context: Context,
    @Named("demoMode") demoMode: Boolean,
    @Named("openContent") openContent: Boolean,
    @Named("apiBaseUrl") apiBaseUrl: String,
) : ViewModel() {

    private val appVersion: String = readVersionName(context)
    private val backendLabel: String = BackendConfig.backendLabel(apiBaseUrl, demoMode, openContent)

    // `combine` only goes up to five typed flows, so the sixth is folded in a
    // second step rather than reaching for an untyped array overload.
    private val baseState = combine(
        settingsRepository.observeThemeMode(),
        settingsRepository.observeDynamicColorEnabled(),
        settingsRepository.observeAutoplayEnabled(),
        settingsRepository.observeAutoplayNextEnabled(),
        settingsRepository.observeWifiOnlyDownloads(),
    ) { theme, dynamicColor, autoplay, autoplayNext, wifiOnly ->
        SettingsUiState(
            themeMode = theme,
            dynamicColorEnabled = dynamicColor,
            autoplayEnabled = autoplay,
            autoplayNextEnabled = autoplayNext,
            wifiOnlyDownloads = wifiOnly,
            appVersion = appVersion,
            isDemoMode = demoMode,
            isOpenContent = openContent,
            backendLabel = backendLabel,
        )
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        baseState,
        settingsRepository.observeDownloadNotificationsEnabled(),
    ) { base, downloadNotifications -> base.copy(downloadNotificationsEnabled = downloadNotifications) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState(appVersion = appVersion, isDemoMode = demoMode, isOpenContent = openContent, backendLabel = backendLabel))

    fun setThemeMode(mode: ThemeMode) = perform { settingsRepository.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = perform { settingsRepository.setDynamicColorEnabled(enabled) }
    fun setAutoplay(enabled: Boolean) = perform { settingsRepository.setAutoplayEnabled(enabled) }
    fun setAutoplayNext(enabled: Boolean) = perform { settingsRepository.setAutoplayNextEnabled(enabled) }
    fun setWifiOnlyDownloads(enabled: Boolean) = perform { settingsRepository.setWifiOnlyDownloads(enabled) }
    fun setDownloadNotifications(enabled: Boolean) = perform { settingsRepository.setDownloadNotificationsEnabled(enabled) }

    /** Section 40 — a real privacy control: wipes the local watch history (what Continue Watching and History are built from). */
    fun clearWatchHistory() = perform { historyRepository.clearHistory() }

    fun clearSearchHistory() = perform { searchRepository.clearRecentSearches() }

    private fun perform(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private fun readVersionName(context: Context): String = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        info.versionName
    }.getOrNull().orEmpty()
}
