package com.flowreel.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.flowreel.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Plain (unencrypted) DataStore is appropriate here — none of these values
 * are sensitive. Auth tokens live in a completely separate,
 * EncryptedSharedPreferences-backed store: see [com.flowreel.core.data.session.AuthTokenStore].
 */
@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color_enabled")
        val AUTOPLAY = booleanPreferencesKey("autoplay_enabled")
        val AUTOPLAY_NEXT = booleanPreferencesKey("autoplay_next_enabled")
        val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("wifi_only_downloads")
        val DOWNLOAD_NOTIFICATIONS = booleanPreferencesKey("download_notifications_enabled")
    }

    override fun observeThemeMode(): Flow<ThemeMode> = dataStore.data.map { prefs ->
        prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    override fun observeDynamicColorEnabled(): Flow<Boolean> =
        dataStore.data.map { it[Keys.DYNAMIC_COLOR] ?: false }

    override suspend fun setDynamicColorEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    override fun observeAutoplayEnabled(): Flow<Boolean> =
        dataStore.data.map { it[Keys.AUTOPLAY] ?: true }

    override suspend fun setAutoplayEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTOPLAY] = enabled }
    }

    override fun observeAutoplayNextEnabled(): Flow<Boolean> =
        dataStore.data.map { it[Keys.AUTOPLAY_NEXT] ?: true }

    override suspend fun setAutoplayNextEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTOPLAY_NEXT] = enabled }
    }

    override fun observeWifiOnlyDownloads(): Flow<Boolean> =
        dataStore.data.map { it[Keys.WIFI_ONLY_DOWNLOADS] ?: true }

    override suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        dataStore.edit { it[Keys.WIFI_ONLY_DOWNLOADS] = enabled }
    }

    override fun observeDownloadNotificationsEnabled(): Flow<Boolean> =
        dataStore.data.map { it[Keys.DOWNLOAD_NOTIFICATIONS] ?: true }

    override suspend fun setDownloadNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.DOWNLOAD_NOTIFICATIONS] = enabled }
    }
}
