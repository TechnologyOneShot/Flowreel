package com.flowreel.core.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.data.mapper.toDomain
import com.flowreel.core.data.mapper.toEntity
import com.flowreel.core.data.paging.HomeFeedRemoteMediator
import com.flowreel.core.data.util.toDomainError
import com.flowreel.core.database.FlowreelDatabase
import com.flowreel.core.database.dao.VideoDao
import com.flowreel.core.model.PlaybackSource
import com.flowreel.core.model.Video
import com.flowreel.core.model.VideoCategory
import com.flowreel.core.network.api.FlowreelApiService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VideoRepositoryImpl @Inject constructor(
    private val api: FlowreelApiService,
    private val videoDao: VideoDao,
    private val database: FlowreelDatabase,
    private val dispatchers: DispatcherProvider,
) : VideoRepository {

    override fun observeVideo(videoId: String): Flow<Video?> =
        videoDao.observe(videoId).map { it?.toDomain() }

    override suspend fun getVideo(videoId: String): DataResult<Video> = withContext(dispatchers.io) {
        runCatching {
            val fresh = api.getVideo(videoId)
            val entity = fresh.toEntity(fetchedAt = System.currentTimeMillis())
            videoDao.upsert(entity)
            entity.toDomain()
        }.fold(
            onSuccess = { DataResult.Success(it) },
            onFailure = { throwable ->
                // Network-first with a cache fallback (Section 28 offline handling).
                val cached = videoDao.getById(videoId)
                if (cached != null) DataResult.Success(cached.toDomain())
                else DataResult.Error(throwable.toDomainError())
            },
        )
    }

    override suspend fun getRelatedVideos(videoId: String): DataResult<List<Video>> = withContext(dispatchers.io) {
        runCatching {
            val related = api.getRelatedVideos(videoId)
            val fetchedAt = System.currentTimeMillis()
            videoDao.upsertAll(related.map { it.toEntity(fetchedAt) })
            related.map { it.toEntity(fetchedAt).toDomain() }
        }.fold(
            onSuccess = { DataResult.Success(it) },
            onFailure = { DataResult.Error(it.toDomainError()) },
        )
    }

    override suspend fun setLiked(videoId: String, isLiked: Boolean): DataResult<Unit> = withContext(dispatchers.io) {
        runCatching {
            // Phase 1-5 only flipped a local flag — no request was ever sent,
            // and the next refresh from the server silently reset it. The
            // server is now told first; Room follows only on success.
            if (isLiked) api.likeVideo(videoId) else api.unlikeVideo(videoId)
            videoDao.setLiked(videoId, isLiked)
        }.fold(
            onSuccess = { DataResult.Success(Unit) },
            onFailure = { DataResult.Error(it.toDomainError()) },
        )
    }

    override fun observeVideosByIds(videoIds: List<String>): Flow<List<Video>> =
        if (videoIds.isEmpty()) kotlinx.coroutines.flow.flowOf(emptyList())
        else videoDao.observeByIds(videoIds).map { list -> list.map { it.toDomain() } }

    @OptIn(ExperimentalPagingApi::class)
    override fun getHomeFeedPager(category: VideoCategory?): Flow<PagingData<Video>> {
        val feedLabel = "home_feed:${category?.name ?: "ALL"}"
        return Pager(
            config = PagingConfig(pageSize = 20, prefetchDistance = 6, enablePlaceholders = false),
            remoteMediator = HomeFeedRemoteMediator(feedLabel, category, api, database, dispatchers),
            pagingSourceFactory = { database.feedDao().pagingSource(feedLabel) },
        ).flow.map { pagingData -> pagingData.map { it.toDomain() } }
    }

    /**
     * Section 4/23 — composes the cached [Video] (already fetched by
     * `getVideo()` before the Watch screen ever calls this — see
     * WatchViewModel.startPlaybackIfNeeded) with the freshly-fetched stream
     * mechanics, rather than issuing a second `/videos/{id}` call: the
     * capability flags and display metadata `PlaybackSource` needs for the
     * media notification are already sitting in Room.
     */
    override suspend fun getPlaybackSource(videoId: String): DataResult<PlaybackSource> = withContext(dispatchers.io) {
        runCatching {
            val video = videoDao.getById(videoId)?.toDomain()
                ?: api.getVideo(videoId).toEntity(System.currentTimeMillis()).also { videoDao.upsert(it) }.toDomain()
            api.getPlaybackSource(videoId).toDomain(videoId, video)
        }.fold(
            onSuccess = { DataResult.Success(it) },
            onFailure = { DataResult.Error(it.toDomainError()) },
        )
    }
}
