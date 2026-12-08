package com.flowreel.core.model

/**
 * Server-declared capability flags (Section 4 / 23). The client NEVER infers
 * these from provider type or content type — every flag is what the backend
 * says is true for this exact video, for this exact user's entitlement.
 * The UI inspects these flags before showing a button (download, PiP,
 * background play, etc.); it never assumes a capability exists.
 */
data class PlaybackCapabilities(
    val streamOnly: Boolean,
    val backgroundPlaybackAllowed: Boolean,
    val pipAllowed: Boolean,
    val offlineAllowed: Boolean,
    val downloadToDeviceAllowed: Boolean,
    val captionsAvailable: Boolean,
    val availableQualities: List<VideoQuality>,
    val adsEnabled: Boolean,
)

enum class VideoQuality { AUTO, Q144P, Q240P, Q360P, Q480P, Q720P, Q1080P, Q1440P, Q2160P }

/**
 * Section 4/23 — the two conceptual media sources. FIRST_PARTY media is
 * fully controllable by this app (background play, PiP, downloads, no ads).
 * YOUTUBE_OFFICIAL media is discovered and played back only through
 * YouTube's own official, embeddable mechanisms and never gets those
 * capabilities regardless of what a naive UI might assume.
 */
enum class MediaProviderType { FIRST_PARTY, YOUTUBE_OFFICIAL }
