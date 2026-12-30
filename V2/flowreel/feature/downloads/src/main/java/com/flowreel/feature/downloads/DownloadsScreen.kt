package com.flowreel.feature.downloads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.flowreel.core.designsystem.theme.Spacing
import com.flowreel.core.model.DownloadItem
import com.flowreel.core.model.DownloadState
import com.flowreel.core.ui.component.EmptyState
import com.flowreel.core.ui.component.VideoThumbnail
import com.flowreel.core.ui.util.toUserMessage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    onVideoClick: (String) -> Unit,
    onBackClick: () -> Unit,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val error by viewModel.error.collectAsState()
    var pendingConfirmation by remember { mutableStateOf<Pair<DownloadItem, DownloadAction>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Downloads") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(vertical = Spacing.spacing8),
        ) {
            item(key = "summary") {
                StorageSummary(
                    usedBytes = uiState.totalUsedBytes,
                    availableBytes = uiState.availableBytes,
                    wifiOnly = uiState.wifiOnly,
                    onWifiOnlyChange = viewModel::setWifiOnly,
                )
            }

            if (!uiState.isLoading && uiState.downloads.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = "No downloads yet",
                        message = "Videos the publisher allows you to keep offline will appear here.",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = Spacing.spacing32),
                    )
                }
            }

            items(uiState.downloads, key = { it.id }) { download ->
                DownloadRow(
                    download = download,
                    onClick = { if (download.state == DownloadState.COMPLETED) onVideoClick(download.videoId) },
                    onAction = { action ->
                        // Section 53 — destructive actions are confirmed first.
                        if (action == DownloadAction.CANCEL || action == DownloadAction.DELETE) {
                            pendingConfirmation = download to action
                        } else {
                            viewModel.perform(download.id, action)
                        }
                    },
                )
            }
        }
    }

    pendingConfirmation?.let { (download, action) ->
        val isDelete = action == DownloadAction.DELETE
        AlertDialog(
            onDismissRequest = { pendingConfirmation = null },
            title = { Text(if (isDelete) "Delete download?" else "Cancel download?") },
            text = {
                Text(
                    if (isDelete) "\"${download.title}\" will be removed from this device."
                    else "Progress on \"${download.title}\" will be discarded.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.perform(download.id, action)
                        pendingConfirmation = null
                    },
                ) { Text(if (isDelete) "Delete" else "Cancel download") }
            },
            dismissButton = { TextButton(onClick = { pendingConfirmation = null }) { Text("Keep") } },
        )
    }

    error?.let { currentError ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text("Something went wrong") },
            text = { Text(currentError.toUserMessage()) },
            confirmButton = { TextButton(onClick = viewModel::dismissError) { Text("OK") } },
        )
    }
}

/** Section 30 — overall storage used, available storage, and the Wi-Fi-only setting. */
@Composable
private fun StorageSummary(
    usedBytes: Long,
    availableBytes: Long,
    wifiOnly: Boolean,
    onWifiOnlyChange: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.spacing16, vertical = Spacing.spacing8),
    ) {
        Text(
            text = "${formatBytes(usedBytes)} used \u00b7 ${formatBytes(availableBytes)} available",
            style = MaterialTheme.typography.titleMedium,
        )
        val total = usedBytes + availableBytes
        if (total > 0) {
            LinearProgressIndicator(
                progress = { (usedBytes.toFloat() / total).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.spacing8),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.spacing12),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Download over Wi-Fi only", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Applies to new and resumed downloads.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = wifiOnly, onCheckedChange = onWifiOnlyChange)
        }
    }
}

@Composable
private fun DownloadRow(
    download: DownloadItem,
    onClick: () -> Unit,
    onAction: (DownloadAction) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val actions = download.state.availableActions()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = download.state == DownloadState.COMPLETED, onClick = onClick)
            .padding(horizontal = Spacing.spacing16, vertical = Spacing.spacing8),
        verticalAlignment = Alignment.Top,
    ) {
        VideoThumbnail(
            imageUrl = download.thumbnailUrl,
            contentDescription = download.title,
            modifier = Modifier.width(120.dp),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = Spacing.spacing12),
        ) {
            Text(
                text = download.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
            )
            Text(
                text = "${download.creatorName} \u00b7 ${download.quality}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            DownloadStatus(download)
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Download options")
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                actions.forEach { action ->
                    DropdownMenuItem(
                        text = { Text(action.label()) },
                        onClick = {
                            menuExpanded = false
                            onAction(action)
                        },
                    )
                }
            }
        }
    }
}

/** Section 30 — state, progress, file size, and expiry, none of it conveyed by color alone (Section 26). */
@Composable
private fun DownloadStatus(download: DownloadItem) {
    val progress = download.progressFraction()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    when (download.state) {
        DownloadState.DOWNLOADING, DownloadState.QUEUED -> {
            if (progress != null && download.state == DownloadState.DOWNLOADING) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.spacing8),
                )
                Text(
                    "${formatBytes(download.bytesDownloaded)} of ${formatBytes(download.totalBytes)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted,
                )
            } else {
                Text(
                    if (download.state == DownloadState.QUEUED) "Queued \u2014 waiting to start" else "Starting\u2026",
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted,
                )
            }
        }
        DownloadState.PAUSED -> {
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.spacing8),
                )
            }
            Text(
                "Paused" + (progress?.let { " \u00b7 ${(it * 100).toInt()}%" } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
            )
        }
        DownloadState.COMPLETED -> {
            val expiry = formatExpiry(download.expiresAt)
            Text(
                listOfNotNull(formatBytes(download.sizeBytes()), expiry).joinToString(" \u00b7 "),
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
            )
        }
        DownloadState.FAILED -> Text(
            "Download failed \u2014 retry from the menu",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        DownloadState.EXPIRED -> Text(
            "Expired \u2014 re-download to watch offline",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        DownloadState.CANCELED -> Text("Canceled", style = MaterialTheme.typography.bodyMedium, color = muted)
    }
}

private fun DownloadAction.label(): String = when (this) {
    DownloadAction.PAUSE -> "Pause"
    DownloadAction.RESUME -> "Resume"
    DownloadAction.RETRY -> "Retry"
    DownloadAction.CANCEL -> "Cancel"
    DownloadAction.DELETE -> "Delete"
}
