package com.flowreel.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowreel.core.common.analytics.Analytics
import com.flowreel.core.common.analytics.AnalyticsEvent
import com.flowreel.core.data.repository.SettingsRepository
import com.flowreel.core.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class ThemeSettings(val themeMode: ThemeMode, val dynamicColor: Boolean)

/**
 * Section 25 — the only thing MainActivity needs from settings: how to dress
 * the whole app. `null` until DataStore has been read, which MainActivity
 * treats as "draw nothing yet" so a saved Dark preference never flashes
 * light first (and nothing blocks the main thread waiting for the read).
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    private val analytics: Analytics,
) : ViewModel() {

    /** Called for every navigation; the route is the template, so no video/creator ids reach analytics. */
    fun onScreenView(route: String?) = analytics.log(AnalyticsEvent.ScreenView(route))

    private val settings: Flow<ThemeSettings?> = combine(
        settingsRepository.observeThemeMode(),
        settingsRepository.observeDynamicColorEnabled(),
    ) { themeMode, dynamicColor -> ThemeSettings(themeMode, dynamicColor) }

    val themeSettings: StateFlow<ThemeSettings?> = settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
