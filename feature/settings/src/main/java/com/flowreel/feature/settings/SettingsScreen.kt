package com.flowreel.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.flowreel.core.designsystem.theme.Spacing
import com.flowreel.core.model.ThemeMode
import kotlinx.coroutines.launch

private enum class ClearTarget { WATCH_HISTORY, SEARCH_HISTORY }

/**
 * Section 31 — every control here is wired to behavior that exists:
 * theme/dynamic color drive MainActivity's FlowreelTheme, autoplay and
 * autoplay-next are read by WatchViewModel, Wi-Fi-only is read when a
 * download is enqueued, and the two "clear" actions really clear. Settings
 * from the brief that have no behavior behind them yet (default quality,
 * data usage, cache size, notification categories) are deliberately absent
 * rather than present-but-inert — see ARCHITECTURE.md.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var pendingClear by remember { mutableStateOf<ClearTarget?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            item(key = "h_appearance") { SectionHeader("Appearance") }
            item(key = "theme") { ThemeChooser(selected = state.themeMode, onSelect = viewModel::setThemeMode) }
            // Dynamic color needs Material You, which only exists on Android 12+.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                item(key = "dynamic") {
                    SwitchRow(
                        title = "Dynamic color",
                        subtitle = "Use colors from your wallpaper instead of Flowreel's palette.",
                        checked = state.dynamicColorEnabled,
                        onCheckedChange = viewModel::setDynamicColor,
                    )
                }
            }

            item(key = "h_playback") { SectionHeader("Playback") }
            item(key = "autoplay") {
                SwitchRow(
                    title = "Autoplay",
                    subtitle = "Start playing as soon as a video opens.",
                    checked = state.autoplayEnabled,
                    onCheckedChange = viewModel::setAutoplay,
                )
            }
            item(key = "autoplay_next") {
                SwitchRow(
                    title = "Autoplay next",
                    subtitle = "When a video ends, play the first related video.",
                    checked = state.autoplayNextEnabled,
                    onCheckedChange = viewModel::setAutoplayNext,
                )
            }

            item(key = "h_downloads") { SectionHeader("Downloads") }
            item(key = "wifi_only") {
                SwitchRow(
                    title = "Download over Wi-Fi only",
                    subtitle = "Applies to new and resumed downloads.",
                    checked = state.wifiOnlyDownloads,
                    onCheckedChange = viewModel::setWifiOnlyDownloads,
                )
            }

            item(key = "h_notifications") { SectionHeader("Notifications") }
            item(key = "download_notifications") {
                SwitchRow(
                    title = "Download notifications",
                    subtitle = "Show progress while downloading, and when a download finishes.",
                    checked = state.downloadNotificationsEnabled,
                    onCheckedChange = viewModel::setDownloadNotifications,
                )
            }
            item(key = "system_notifications") {
                ListItem(
                    headlineContent = { Text("Notification categories") },
                    supportingContent = { Text("Choose which kinds of notification Flowreel can send, in system settings.") },
                    modifier = Modifier.clickable { runCatching { context.startActivity(systemNotificationSettingsIntent(context)) } },
                )
            }

            item(key = "h_privacy") { SectionHeader("Privacy") }
            item(key = "clear_watch") {
                ListItem(
                    headlineContent = { Text("Clear watch history") },
                    supportingContent = { Text("Removes your History and Continue watching.") },
                    modifier = Modifier.clickable { pendingClear = ClearTarget.WATCH_HISTORY },
                )
            }
            item(key = "clear_search") {
                ListItem(
                    headlineContent = { Text("Clear search history") },
                    supportingContent = { Text("Removes your recent searches.") },
                    modifier = Modifier.clickable { pendingClear = ClearTarget.SEARCH_HISTORY },
                )
            }

            item(key = "h_about") { SectionHeader("About") }
            item(key = "about") {
                ListItem(
                    headlineContent = { Text("Flowreel") },
                    supportingContent = { Text(if (state.appVersion.isBlank()) "Version unavailable" else "Version ${state.appVersion}") },
                )
            }
            item(key = "backend") {
                ListItem(
                    headlineContent = { Text("Backend") },
                    supportingContent = { Text(state.backendLabel.ifBlank { "Unknown" }) },
                )
            }
            if (state.isDemoMode) {
                item(key = "demo_mode") {
                    ListItem(
                        headlineContent = { Text(if (state.isOpenContent) "Open content" else "Demo mode") },
                        supportingContent = {
                            Text(
                                if (state.isOpenContent) {
                                    "No backend of our own is configured, so the videos here are real ones read live from PeerTube and the Internet Archive " +
                                        "(free, open sources). The app is read-only for them: the account is a simulated local one, and liking, following and " +
                                        "commenting are not available. Downloads are not offered yet. Point the app at a backend with -Pflowreel.apiBaseUrl (see BACKEND.md)."
                                } else
                                "No backend is configured, so Flowreel is showing built-in sample content and a fake account. " +
                                    "Likes, follows, comments and playlists you make here are simulated in this app's memory — " +
                                    "none of it is saved on any server, and it is lost when the app closes. " +
                                    "Point the app at a real backend with -Pflowreel.apiBaseUrl (see BACKEND.md).",
                            )
                        },
                    )
                }
                item(key = "demo_attribution") {
                    ListItem(
                        headlineContent = { Text("Sample media credits") },
                        supportingContent = {
                            Text(
                                "Big Buck Bunny, Elephants Dream, Sintel and Tears of Steel are \u00a9 Blender Foundation, " +
                                    "licensed Creative Commons Attribution (CC BY). The bundled test clips were generated for " +
                                    "this app. Other samples are public developer test media.",
                            )
                        },
                    )
                }
            }
        }
    }

    pendingClear?.let { target ->
        val isWatch = target == ClearTarget.WATCH_HISTORY
        AlertDialog(
            onDismissRequest = { pendingClear = null },
            title = { Text(if (isWatch) "Clear watch history?" else "Clear search history?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (isWatch) viewModel.clearWatchHistory() else viewModel.clearSearchHistory()
                        pendingClear = null
                        scope.launch { snackbarHostState.showSnackbar(if (isWatch) "Watch history cleared" else "Search history cleared") }
                    },
                ) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { pendingClear = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .semantics { heading() } // lets TalkBack users jump between sections
            .padding(start = Spacing.spacing16, end = Spacing.spacing16, top = Spacing.spacing24, bottom = Spacing.spacing8),
    )
}

/** Section 26 — a real radio group (`selectableGroup` + `Role.RadioButton`) so TalkBack announces "1 of 3, selected". */
@Composable
private fun ThemeChooser(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(modifier = Modifier.selectableGroup()) {
        ThemeMode.entries.forEach { mode ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .selectable(selected = mode == selected, onClick = { onSelect(mode) }, role = Role.RadioButton)
                    .padding(horizontal = Spacing.spacing16),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = mode == selected, onClick = null)
                Text(text = mode.label(), modifier = Modifier.padding(start = Spacing.spacing16))
            }
        }
    }
}

/** The whole row toggles (not just the thumb) and is announced as one switch — a 48dp+ touch target (Section 26). */
@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = Spacing.spacing16, vertical = Spacing.spacing8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = Spacing.spacing16))
    }
}

/**
 * The per-category switches (download progress, download results) live in
 * Android's own notification settings, not duplicated in-app. The dedicated
 * app-notification page needs API 26; below that, app details is the nearest
 * place the user can reach the same switch.
 */
private fun systemNotificationSettingsIntent(context: Context): Intent =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    }
