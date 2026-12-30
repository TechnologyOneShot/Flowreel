package com.flowreel.core.data.util

import com.flowreel.core.data.repository.HistoryEntry
import com.flowreel.core.data.repository.VideoRepository
import com.flowreel.core.model.Video
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Shared by Home's Continue Watching row and the full History screen: both
 * need [HistoryEntry] (videoId + progress + lastPlayedAt) resolved into full
 * [Video] cards, most-recently-played first. A small top-level extension
 * function rather than a new "use case" layer — the project doesn't
 * otherwise have one, and logic shared by exactly two ViewModels isn't
 * reason enough to add a whole new architectural tier.
 */
fun VideoRepository.resolveToVideos(entries: List<HistoryEntry>): Flow<List<Video>> {
    if (entries.isEmpty()) return flowOf(emptyList())
    val lastPlayedById = entries.associate { it.videoId to it.lastPlayedAt }
    val progressById = entries.associate { it.videoId to it.progress }
    return observeVideosByIds(entries.map { it.videoId }).map { videos ->
        videos
            .map { video -> video.copy(progress = progressById[video.id]) }
            .sortedByDescending { video -> lastPlayedById[video.id] ?: 0L }
    }
}
