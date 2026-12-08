package com.flowreel.core.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.data.mapper.toDomain
import com.flowreel.core.data.mapper.toEntity
import com.flowreel.core.data.paging.PageTokenPagingSource
import com.flowreel.core.data.util.cacheVideos
import com.flowreel.core.data.util.toDomainError
import com.flowreel.core.database.dao.CreatorDao
import com.flowreel.core.database.dao.VideoDao
import com.flowreel.core.model.Creator
import com.flowreel.core.model.Video
import com.flowreel.core.network.api.FlowreelApiService
import com.flowreel.core.network.dto.PageDto
import com.flowreel.core.network.dto.VideoDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CreatorRepositoryImpl @Inject constructor(
    private val api: FlowreelApiService,
    private val creatorDao: CreatorDao,
    private val videoDao: VideoDao,
    private val dispatchers: DispatcherProvider,
) : CreatorRepository {

    override fun observeCreator(creatorId: String): Flow<Creator?> =
        creatorDao.observe(creatorId).map { it?.toDomain() }

    override suspend fun getCreator(creatorId: String): DataResult<Creator> = withContext(dispatchers.io) {
        runCatching {
            val entity = api.getCreator(creatorId).toEntity(fetchedAt = System.currentTimeMillis())
            creatorDao.upsert(entity)
            entity.toDomain()
        }.fold(
            onSuccess = { DataResult.Success(it) },
            // Network-first with a cache fallback, like getVideo (Section 28).
            onFailure = { throwable ->
                creatorDao.getById(creatorId)?.let { DataResult.Success(it.toDomain()) }
                    ?: DataResult.Error(throwable.toDomainError())
            },
        )
    }

    override fun creatorVideosPaged(creatorId: String): Flow<PagingData<Video>> =
        pagedVideos { token, size -> api.getCreatorVideos(creatorId, token, size) }

    override fun subscriptionFeedPaged(): Flow<PagingData<Video>> =
        pagedVideos { token, size -> api.getSubscriptionFeed(token, size) }

    override suspend fun setSubscribed(creatorId: String, isSubscribed: Boolean): DataResult<Unit> =
        withContext(dispatchers.io) {
            runCatching {
                // Server first; the local flag (which the UI observes) only
                // follows on success, so a failed request never shows as done.
                if (isSubscribed) api.subscribe(creatorId) else api.unsubscribe(creatorId)
                creatorDao.setSubscribed(creatorId, isSubscribed)
            }.fold(
                onSuccess = { DataResult.Success(Unit) },
                onFailure = { DataResult.Error(it.toDomainError()) },
            )
        }

    /** Refresh once per new collector, then stream Room — the same shape as PlaylistRepositoryImpl.observePlaylists. */
    override fun observeSubscriptions(): Flow<List<Creator>> = flow {
        runCatching {
            val now = System.currentTimeMillis()
            // `isSubscribed = true` is forced: this endpoint *is* the list of
            // subscriptions, whether or not the payload repeats the flag.
            creatorDao.replaceSubscriptions(api.getSubscriptions().map { it.toEntity(now).copy(isSubscribed = true) })
        }
        emitAll(creatorDao.observeSubscribed().map { list -> list.map { it.toDomain() } })
    }

    private fun pagedVideos(loadPage: suspend (pageToken: String?, pageSize: Int) -> PageDto<VideoDto>): Flow<PagingData<Video>> =
        Pager(PagingConfig(pageSize = 20, enablePlaceholders = false)) {
            PageTokenPagingSource { token, size -> loadPage(token, size).also { videoDao.cacheVideos(it.items) } }
        }.flow.map { pagingData ->
            pagingData.map { dto -> dto.toEntity(fetchedAt = System.currentTimeMillis()).toDomain() }
        }
}
