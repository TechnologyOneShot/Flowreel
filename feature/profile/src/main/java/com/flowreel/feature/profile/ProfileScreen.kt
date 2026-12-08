package com.flowreel.feature.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.flowreel.core.designsystem.theme.Spacing
import com.flowreel.core.model.error.DomainError
import com.flowreel.core.ui.component.CreatorAvatar
import com.flowreel.core.ui.util.toUserMessage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onSettingsClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onWatchLaterClick: () -> Unit,
    onPlaylistsClick: () -> Unit,
    onDownloadsClick: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    var confirmSignOut by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        viewModel.onAuthorizationResult(result.data)
    }
    LaunchedEffect(Unit) {
        viewModel.authorizationIntents.collect { intent -> launcher.launch(intent) }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Profile") }) }) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            item(key = "account") {
                AccountHeader(
                    state = state,
                    isDemoMode = viewModel.isDemoMode,
                    onSignInClick = viewModel::onSignInClick,
                    onSignOutClick = { confirmSignOut = true },
                )
            }
            item(key = "divider") { HorizontalDivider(modifier = Modifier.padding(vertical = Spacing.spacing8)) }
            item(key = "history") { NavRow("Watch history", Icons.Filled.History, onHistoryClick) }
            item(key = "watch_later") { NavRow("Watch later", Icons.Filled.Schedule, onWatchLaterClick) }
            item(key = "playlists") { NavRow("Playlists", Icons.Filled.PlaylistPlay, onPlaylistsClick) }
            item(key = "downloads") { NavRow("Downloads", Icons.Filled.Download, onDownloadsClick) }
            item(key = "settings") { NavRow("Settings", Icons.Filled.Settings, onSettingsClick) }
        }
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out?") },
            text = { Text("Downloads, watch history, and Watch later stay on this device. Playlists and subscriptions stay with your account.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.signOut()
                        confirmSignOut = false
                    },
                ) { Text("Sign out") }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AccountHeader(state: ProfileUiState, isDemoMode: Boolean, onSignInClick: () -> Unit, onSignOutClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(Spacing.spacing16),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.user.isSignedIn) {
            Avatar(state)
            Spacer(Modifier.height(Spacing.spacing12))
            Text(state.user.displayName, style = MaterialTheme.typography.titleLarge)
            Text("Signed in", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Spacing.spacing16))
            OutlinedButton(onClick = onSignOutClick) { Text("Sign out") }
        } else {
            Text("Sign in to follow creators, like and comment on videos, and keep your playlists with your account.", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Spacing.spacing4))
            // Section 32 — anonymous use is a first-class mode, not a degraded one.
            if (isDemoMode) {
                // Never let a fake account be mistaken for a real one.
                Text(
                    "Demo mode: this signs you in as a fake \"Demo User\" so you can try likes, follows, comments and playlists. Nothing is saved anywhere real.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(Spacing.spacing4))
            }
            Text("You can keep using Flowreel without an account.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Spacing.spacing16))
            Button(onClick = onSignInClick, enabled = !state.isSigningIn) {
                if (state.isSigningIn) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(Spacing.spacing8))
                    Text("Signing in\u2026")
                } else {
                    Text("Sign in")
                }
            }
            state.signInError?.let { error ->
                Spacer(Modifier.height(Spacing.spacing8))
                Text(
                    error.toSignInMessage(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    // Spoken as soon as it appears, so a screen-reader user isn't left wondering why nothing happened.
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun Avatar(state: ProfileUiState) {
    val avatarUrl = state.user.avatarUrl
    if (avatarUrl != null) {
        CreatorAvatar(imageUrl = avatarUrl, contentDescription = state.user.displayName, size = 72.dp)
    } else {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = state.user.displayName.firstOrNull()?.uppercase() ?: "?",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun NavRow(title: String, icon: ImageVector, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, contentDescription = null, modifier = Modifier.size(16.dp)) },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    )
}

/**
 * The generic DomainError.Auth message says "Your session expired", which is
 * the wrong thing to tell someone whose *sign-in* just failed — so only a
 * network problem gets its specific message here; everything else is the
 * plain, honest one (Section 29).
 */
private fun DomainError.toSignInMessage(): String =
    if (this is DomainError.Network) toUserMessage() else "Couldn't sign in. Please try again."
