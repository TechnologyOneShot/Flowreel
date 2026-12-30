package com.flowreel.app.navigation

/**
 * Central route registry (Section 34). Only IDs cross a navigation boundary
 * — screens load their own data from repositories by ID, never via a
 * serialized domain model passed as a nav argument (Rule: no huge objects
 * through savedState; also keeps process-death restoration cheap).
 */
sealed class FlowreelDestination(val route: String) {

    // Top-level destinations — shown in the bottom navigation bar.
    data object Home : FlowreelDestination("home")
    data object Explore : FlowreelDestination("explore")
    data object Subscriptions : FlowreelDestination("subscriptions")
    data object Library : FlowreelDestination("library")
    data object Profile : FlowreelDestination("profile")

    // Secondary destinations.
    data object Search : FlowreelDestination("search")
    data object History : FlowreelDestination("history")
    data object WatchLater : FlowreelDestination("watch_later")
    data object Downloads : FlowreelDestination("downloads")
    data object Playlists : FlowreelDestination("playlists")
    data object Settings : FlowreelDestination("settings")

    data object Watch : FlowreelDestination("watch/{videoId}") {
        const val ARG_VIDEO_ID = "videoId"
        fun createRoute(videoId: String) = "watch/$videoId"
    }

    data object Creator : FlowreelDestination("creator/{creatorId}") {
        const val ARG_CREATOR_ID = "creatorId"
        fun createRoute(creatorId: String) = "creator/$creatorId"
    }

    data object Playlist : FlowreelDestination("playlist/{playlistId}") {
        const val ARG_PLAYLIST_ID = "playlistId"
        fun createRoute(playlistId: String) = "playlist/$playlistId"
    }
}

val TOP_LEVEL_DESTINATIONS = listOf(
    FlowreelDestination.Home,
    FlowreelDestination.Explore,
    FlowreelDestination.Subscriptions,
    FlowreelDestination.Library,
    FlowreelDestination.Profile,
)
