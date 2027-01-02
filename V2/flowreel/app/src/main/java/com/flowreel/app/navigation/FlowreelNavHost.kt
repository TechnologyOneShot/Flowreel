package com.flowreel.app.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.flowreel.app.miniplayer.MiniPlayerHost
import com.flowreel.feature.downloads.DownloadsScreen
import com.flowreel.feature.home.HomeScreen
import com.flowreel.feature.library.HistoryScreen
import com.flowreel.feature.library.LibraryHubScreen
import com.flowreel.feature.library.PlaylistDetailScreen
import com.flowreel.feature.library.PlaylistsScreen
import com.flowreel.feature.library.WatchLaterScreen
import com.flowreel.feature.profile.ProfileScreen
import com.flowreel.feature.search.SearchScreen
import com.flowreel.feature.settings.SettingsScreen
import com.flowreel.feature.subscriptions.CreatorScreen
import com.flowreel.feature.subscriptions.SubscriptionsScreen
import com.flowreel.feature.watch.WatchScreen

/**
 * Root navigation graph (Section 34). Every destination is a real,
 * fully-wired screen as of Phase 6b except **Explore**, which is still the
 * explicitly-labeled [PlaceholderScreen] from Phase 1 — Section 5 lists it,
 * but no phase in the plan (Section 60) builds it, so it says so on screen
 * rather than naming a phase that has already passed.
 *
 * [MiniPlayerHost] is deliberately called OUTSIDE any `composable {}` block
 * — as a Scaffold-level sibling of [NavHost] — so its ViewModel resolves
 * against the Activity rather than a single nav back-stack entry and
 * survives navigation between screens (Section 9).
 */
@Composable
fun FlowreelNavHost(navController: NavHostController) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showBottomBar = TOP_LEVEL_DESTINATIONS.any { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
    }
    // Section 9 — the mini-player never shows on top of the full Watch
    // screen itself; everywhere else in the app, it does.
    val showMiniPlayer = currentDestination?.route != FlowreelDestination.Watch.route

    Scaffold(
        bottomBar = {
            Column {
                if (showMiniPlayer) {
                    MiniPlayerHost(
                        onExpand = { videoId -> navController.navigate(FlowreelDestination.Watch.createRoute(videoId)) },
                    )
                }
                if (showBottomBar) FlowreelBottomBar(navController)
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = FlowreelDestination.Home.route,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
        ) {
            composable(FlowreelDestination.Home.route) {
                HomeScreen(
                    onVideoClick = { videoId -> navController.navigate(FlowreelDestination.Watch.createRoute(videoId)) },
                    onSearchClick = { navController.navigate(FlowreelDestination.Search.route) },
                    onProfileClick = { navController.navigate(FlowreelDestination.Profile.route) },
                )
            }
            composable(FlowreelDestination.Explore.route) {
                PlaceholderScreen(title = "Explore", phase = "a later phase — it isn't scheduled yet; see the README")
            }
            composable(FlowreelDestination.Subscriptions.route) {
                SubscriptionsScreen(
                    onVideoClick = { videoId -> navController.navigate(FlowreelDestination.Watch.createRoute(videoId)) },
                    onCreatorClick = { creatorId -> navController.navigate(FlowreelDestination.Creator.createRoute(creatorId)) },
                    onSignInClick = { navController.navigate(FlowreelDestination.Profile.route) },
                )
            }
            composable(FlowreelDestination.Library.route) {
                LibraryHubScreen(
                    onHistoryClick = { navController.navigate(FlowreelDestination.History.route) },
                    onWatchLaterClick = { navController.navigate(FlowreelDestination.WatchLater.route) },
                    onPlaylistsClick = { navController.navigate(FlowreelDestination.Playlists.route) },
                    onDownloadsClick = { navController.navigate(FlowreelDestination.Downloads.route) },
                )
            }
            composable(FlowreelDestination.Profile.route) {
                ProfileScreen(
                    onSettingsClick = { navController.navigate(FlowreelDestination.Settings.route) },
                    onHistoryClick = { navController.navigate(FlowreelDestination.History.route) },
                    onWatchLaterClick = { navController.navigate(FlowreelDestination.WatchLater.route) },
                    onPlaylistsClick = { navController.navigate(FlowreelDestination.Playlists.route) },
                    onDownloadsClick = { navController.navigate(FlowreelDestination.Downloads.route) },
                )
            }
            composable(FlowreelDestination.Search.route) {
                SearchScreen(
                    onVideoClick = { videoId -> navController.navigate(FlowreelDestination.Watch.createRoute(videoId)) },
                    onBackClick = { navController.popBackStack() },
                )
            }
            composable(FlowreelDestination.History.route) {
                HistoryScreen(
                    onVideoClick = { videoId -> navController.navigate(FlowreelDestination.Watch.createRoute(videoId)) },
                    onBackClick = { navController.popBackStack() },
                )
            }
            composable(FlowreelDestination.WatchLater.route) {
                WatchLaterScreen(
                    onVideoClick = { videoId -> navController.navigate(FlowreelDestination.Watch.createRoute(videoId)) },
                    onBackClick = { navController.popBackStack() },
                )
            }
            composable(FlowreelDestination.Downloads.route) {
                DownloadsScreen(
                    onVideoClick = { videoId -> navController.navigate(FlowreelDestination.Watch.createRoute(videoId)) },
                    onBackClick = { navController.popBackStack() },
                )
            }
            composable(FlowreelDestination.Playlists.route) {
                PlaylistsScreen(
                    onPlaylistClick = { playlistId -> navController.navigate(FlowreelDestination.Playlist.createRoute(playlistId)) },
                    onBackClick = { navController.popBackStack() },
                    onSignInClick = { navController.navigate(FlowreelDestination.Profile.route) },
                )
            }
            composable(FlowreelDestination.Settings.route) {
                SettingsScreen(onBackClick = { navController.popBackStack() })
            }
            composable(
                route = FlowreelDestination.Watch.route,
                arguments = listOf(navArgument(FlowreelDestination.Watch.ARG_VIDEO_ID) { type = NavType.StringType }),
                // Section 37 — the share links Phase 2 started producing
                // (`flowreel://video/{id}`), the "download complete" notification's
                // tap target, and (once the domain's Digital Asset Links file is
                // published) the HTTPS app link. The manifest's intent filters
                // only deliver the Intent; without these, nothing routed it.
                deepLinks = listOf(
                    navDeepLink { uriPattern = "flowreel://video/{${FlowreelDestination.Watch.ARG_VIDEO_ID}}" },
                    navDeepLink { uriPattern = "https://flowreel.example.com/video/{${FlowreelDestination.Watch.ARG_VIDEO_ID}}" },
                ),
            ) {
                WatchScreen(
                    onVideoClick = { videoId -> navController.navigate(FlowreelDestination.Watch.createRoute(videoId)) },
                    onBackClick = { navController.popBackStack() },
                    onCreatorClick = { creatorId -> navController.navigate(FlowreelDestination.Creator.createRoute(creatorId)) },
                    onSignInClick = { navController.navigate(FlowreelDestination.Profile.route) },
                )
            }
            composable(
                route = FlowreelDestination.Creator.route,
                arguments = listOf(navArgument(FlowreelDestination.Creator.ARG_CREATOR_ID) { type = NavType.StringType }),
            ) {
                CreatorScreen(
                    onVideoClick = { videoId -> navController.navigate(FlowreelDestination.Watch.createRoute(videoId)) },
                    onBackClick = { navController.popBackStack() },
                    onSignInClick = { navController.navigate(FlowreelDestination.Profile.route) },
                )
            }
            composable(
                route = FlowreelDestination.Playlist.route,
                arguments = listOf(navArgument(FlowreelDestination.Playlist.ARG_PLAYLIST_ID) { type = NavType.StringType }),
            ) {
                PlaylistDetailScreen(
                    onVideoClick = { videoId -> navController.navigate(FlowreelDestination.Watch.createRoute(videoId)) },
                    onBackClick = { navController.popBackStack() },
                )
            }
        }
    }
}
