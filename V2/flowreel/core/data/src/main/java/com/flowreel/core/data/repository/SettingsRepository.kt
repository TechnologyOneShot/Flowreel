package com.flowreel.core.data.repository

import com.flowreel.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow

/**
 * Section 31 — user-facing preferences, backed by DataStore (Section 18: a
 * dedicated store for small, frequently-read key/value settings, distinct
 * from the relational [com.flowreel.core.database.entity.SettingsEntity]
 * table reserved for settings that need SQL joins).
 */
interface SettingsRepository {
    fun observeThemeMode(): Flow<ThemeMode>
    suspend fun setThemeMode(mode: ThemeMode)

    fun observeDynamicColorEnabled(): Flow<Boolean>
    suspend fun setDynamicColorEnabled(enabled: Boolean)

    /** Section 50 — start playing as soon as a video opens. */
    fun observeAutoplayEnabled(): Flow<Boolean>
    suspend fun setAutoplayEnabled(enabled: Boolean)

    /** Section 50 — when a video ends, move on to the first related video. */
    fun observeAutoplayNextEnabled(): Flow<Boolean>
    suspend fun setAutoplayNextEnabled(enabled: Boolean)

    fun observeWifiOnlyDownloads(): Flow<Boolean>
    suspend fun setWifiOnlyDownloads(enabled: Boolean)

    /** Section 38 — progress and completion notifications for downloads; read when a download is enqueued. */
    fun observeDownloadNotificationsEnabled(): Flow<Boolean>
    suspend fun setDownloadNotificationsEnabled(enabled: Boolean)
}
