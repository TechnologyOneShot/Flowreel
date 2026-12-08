package com.flowreel.core.model

/**
 * What :core:player needs to start playback — deliberately its own type
 * rather than reusing the network layer's PlaybackSourceDto, so :core:player
 * never has to depend on :core:network (Section: strict layering in
 * ARCHITECTURE.md). :core:data composes this from two already-available
 * sources: the cached [Video] (title/creator/artwork/capabilities) and the
 * freshly-fetched PlaybackSourceDto (stream URL/DRM/captions) — see
 * VideoRepositoryImpl.getPlaybackSource and ARCHITECTURE.md's Phase 4 notes
 * for why the display/capability fields were added here in Phase 4 rather
 * than Phase 2 (there was no MediaSession to populate yet).
 */
data class PlaybackSource(
    val videoId: String,
    val title: String,
    val creatorName: String,
    val artworkUrl: String,
    val streamUrl: String,
    val drmLicenseUrl: String?,
    val mimeType: String,
    val availableQualities: List<VideoQuality>,
    val captionTracks: List<CaptionTrack>,
    /** Section 10 — the ONLY thing that lets background playback continue when the app leaves the foreground; server-authoritative, never inferred client-side. */
    val backgroundPlaybackAllowed: Boolean,
    val pipAllowed: Boolean,
)

data class CaptionTrack(
    val languageCode: String,
    val label: String,
    val url: String,
)
