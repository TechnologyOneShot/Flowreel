package com.flowreel.core.data.repository

import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.data.mapper.toDomain
import com.flowreel.core.database.dao.WatchLaterDao
import com.flowreel.core.database.entity.WatchLaterEntity
import com.flowreel.core.model.Video
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WatchLaterRepositoryImpl @Inject constructor(
    private val watchLaterDao: WatchLaterDao,
    private val dispatchers: DispatcherProvider,
) : WatchLaterRepository {

    override fun observeAll(): Flow<List<Video>> =
        watchLaterDao.observeAllVideos().map { list -> list.map { it.toDomain() } }

    override fun observeIsSaved(videoId: String): Flow<Boolean> = watchLaterDao.observeIsSaved(videoId)

    override suspend fun add(videoId: String) = withContext(dispatchers.io) {
        watchLaterDao.add(WatchLaterEntity(videoId = videoId, addedAt = System.currentTimeMillis()))
    }

    override suspend fun remove(videoId: String) = withContext(dispatchers.io) {
        watchLaterDao.remove(videoId)
    }
}
