package com.flowreel.core.data.util

import com.flowreel.core.data.mapper.toEntity
import com.flowreel.core.database.dao.VideoDao
import com.flowreel.core.network.dto.VideoDto

/**
 * Anything that shows a video card must also have that video in the `videos`
 * table, because Watch Later, playlists, history and downloads all resolve a
 * videoId by joining against it. Home's RemoteMediator and `getVideo` already
 * cached; search results, creator pages and the subscriptions feed did not,
 * so "Save to Watch Later" on a search result silently saved nothing visible.
 */
internal suspend fun VideoDao.cacheVideos(videos: List<VideoDto>) {
    if (videos.isEmpty()) return
    val fetchedAt = System.currentTimeMillis()
    upsertAll(videos.map { it.toEntity(fetchedAt) })
}
