package com.flowreel.core.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.PagingData
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.model.PlaybackSource
import com.flowreel.core.model.Video
import com.flowreel.core.model.VideoCategory
import kotlinx.coroutines.flow.Flow

interface VideoRepository {
    fun observeVideo(videoId: String): Flow<Video?>
    suspend fun getVideo(videoId: String): DataResult<Video>
    suspend fun getRelatedVideos(videoId: String): DataResult<List<Video>>
    suspend fun setLiked(videoId: String, isLiked: Boolean): DataResult<Unit>

    /** Section 6 — resolves a set of ids (e.g. from HistoryRepository) into full cards for a row like Continue Watching. */
    fun observeVideosByIds(videoIds: List<String>): Flow<List<Video>>

    /**
     * Section 6/64 — a Paging 3 feed backed by Room, kept fresh by a
     * RemoteMediator (see HomeFeedRemoteMediator). Passing the same
     * [category] returns the same underlying feed on every call, so the
     * ViewModel can safely `cachedIn(viewModelScope)` this per category.
     */
    @OptIn(ExperimentalPagingApi::class)
    fun getHomeFeedPager(category: VideoCategory? = null): Flow<PagingData<Video>>

    /** Section 8/48 — the actual stream/DRM/caption info :core:player needs to start playback. */
    suspend fun getPlaybackSource(videoId: String): DataResult<PlaybackSource>
}
