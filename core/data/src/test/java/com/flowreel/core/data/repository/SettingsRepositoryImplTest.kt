package com.flowreel.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.flowreel.core.model.ThemeMode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A real DataStore over a temp file — this is exactly the layer whose defaults and fallbacks users feel. */
class SettingsRepositoryImplTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: SettingsRepositoryImpl

    @Before
    fun setUp() {
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("settings.preferences_pb") }
        repository = SettingsRepositoryImpl(dataStore)
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `defaults favor the system theme, brand colors, autoplay on, and Wi-Fi-only downloads`() = runTest {
        assertThat(repository.observeThemeMode().first()).isEqualTo(ThemeMode.SYSTEM)
        assertThat(repository.observeDynamicColorEnabled().first()).isFalse()
        assertThat(repository.observeAutoplayEnabled().first()).isTrue()
        assertThat(repository.observeAutoplayNextEnabled().first()).isTrue()
        assertThat(repository.observeWifiOnlyDownloads().first()).isTrue()
        assertThat(repository.observeDownloadNotificationsEnabled().first()).isTrue()
    }

    @Test
    fun `a chosen theme persists`() = runTest {
        repository.setThemeMode(ThemeMode.DARK)
        assertThat(repository.observeThemeMode().first()).isEqualTo(ThemeMode.DARK)
    }

    @Test
    fun `autoplay and autoplay-next are independent switches`() = runTest {
        repository.setAutoplayNextEnabled(false)
        assertThat(repository.observeAutoplayNextEnabled().first()).isFalse()
        assertThat(repository.observeAutoplayEnabled().first()).isTrue()
    }

    @Test
    fun `an unrecognized stored theme falls back to system instead of crashing`() = runTest {
        dataStore.edit { it[stringPreferencesKey("theme_mode")] = "NOT_A_THEME_ANY_MORE" }
        assertThat(repository.observeThemeMode().first()).isEqualTo(ThemeMode.SYSTEM)
    }
}
