package com.flowreel.feature.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api

private data class LibraryRow(val title: String, val icon: ImageVector, val onClick: () -> Unit)

/**
 * Section 53 — a hub of rows rather than a TabRow: matches the Library tree
 * in Section 5 (History / Watch Later / Downloads / Playlists as distinct
 * destinations, not sub-tabs of one screen), and each row is its own nav
 * route so back/deep-linking work normally for each sub-section.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryHubScreen(
    onHistoryClick: () -> Unit,
    onWatchLaterClick: () -> Unit,
    onPlaylistsClick: () -> Unit,
    onDownloadsClick: () -> Unit,
) {
    val rows = listOf(
        LibraryRow("History", Icons.Filled.History, onHistoryClick),
        LibraryRow("Watch later", Icons.Filled.Schedule, onWatchLaterClick),
        LibraryRow("Playlists", Icons.Filled.PlaylistPlay, onPlaylistsClick),
        LibraryRow("Downloads", Icons.Filled.Download, onDownloadsClick),
    )

    Scaffold(
        topBar = { TopAppBar(title = { Text("Library") }) },
    ) { innerPadding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            items(rows, key = { it.title }) { row ->
                ListItem(
                    headlineContent = { Text(row.title) },
                    leadingContent = { Icon(row.icon, contentDescription = null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, contentDescription = null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = row.onClick),
                )
            }
        }
    }
}
