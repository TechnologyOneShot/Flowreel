package com.flowreel.core.data.repository

import com.flowreel.core.model.VideoProgress
import kotlinx.coroutines.flow.Flow

/**
 * Section 17/52 — [recordProgress] is called often during playback, but this
 * repository never throttles on its own; the caller decides *when* to call
 * it (every N seconds, on pause, on backgrounding, on stop) — that
 * throttling policy lives in :core:player's PlaybackManager (Phase 2).
 */
interface HistoryRepository {
    fun observeHistory(limit: Int = 200): Flow<List<HistoryEntry>>
    fun observeContinueWatching(limit: Int = 20): Flow<List<HistoryEntry>>
    suspend fun recordProgress(videoId: String, positionMillis: Long, durationMillis: Long)
    suspend fun removeFromHistory(videoId: String)
    suspend fun clearHistory()

    /** Section 17 — a one-shot lookup for the Watch screen's "resume from where you left off" check. */
    suspend fun getProgress(videoId: String): VideoProgress?
}

data class HistoryEntry(
    val videoId: String,
    val progress: VideoProgress,
    val lastPlayedAt: Long,
)
