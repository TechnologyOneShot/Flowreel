package com.flowreel.feature.settings

import com.flowreel.core.model.ThemeMode

data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = false,
    val autoplayEnabled: Boolean = true,
    val autoplayNextEnabled: Boolean = true,
    val wifiOnlyDownloads: Boolean = true,
    val downloadNotificationsEnabled: Boolean = true,
    val appVersion: String = "",
    val isDemoMode: Boolean = false,
    /** Demo mode whose videos are real (PeerTube and the Internet Archive) instead of the built-in samples. */
    val isOpenContent: Boolean = false,
    /** What the app talks to: the backend's host, or the demo label (see BackendConfig.backendLabel). */
    val backendLabel: String = "",
)

internal fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "System default"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
}
