package com.flowreel.core.data.repository

import com.flowreel.core.model.Video
import kotlinx.coroutines.flow.Flow

/**
 * Section 14/53 — a dedicated, locally-stored list (Section 21 lists no
 * backend endpoint for it, unlike Playlists). This supersedes Phase 1's
 * `VideoRepository.setSaved()`/`observeSavedVideos()`, which conflated a
 * generic server-mirrored "saved" flag with what Section 53's Library
 * screen actually calls "Watch Later" — those two methods were never wired
 * to any UI and have been removed; this is the real feature. See
 * ARCHITECTURE.md.
 */
interface WatchLaterRepository {
    fun observeAll(): Flow<List<Video>>
    fun observeIsSaved(videoId: String): Flow<Boolean>
    suspend fun add(videoId: String)
    suspend fun remove(videoId: String)
}
