package com.flowreel.core.data.repository

import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.database.dao.HistoryDao
import com.flowreel.core.database.entity.HistoryEntity
import com.flowreel.core.model.VideoProgress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HistoryRepositoryImpl @Inject constructor(
    private val historyDao: HistoryDao,
    private val dispatchers: DispatcherProvider,
) : HistoryRepository {

    // Section 17 — anything at or beyond this fraction counts as "finished":
    // Continue Watching won't offer to resume it, and playback restarts from 0.
    private val completionThreshold = 0.95f

    override fun observeHistory(limit: Int): Flow<List<HistoryEntry>> =
        historyDao.observeRecent(limit).map { entities -> entities.map { it.toEntry() } }

    override fun observeContinueWatching(limit: Int): Flow<List<HistoryEntry>> =
        historyDao.observeContinueWatching(limit).map { entities -> entities.map { it.toEntry() } }

    override suspend fun recordProgress(videoId: String, positionMillis: Long, durationMillis: Long) =
        withContext(dispatchers.io) {
            val fraction = if (durationMillis > 0) positionMillis.toFloat() / durationMillis else 0f
            historyDao.upsert(
                HistoryEntity(
                    videoId = videoId,
                    positionMillis = positionMillis,
                    durationMillis = durationMillis,
                    lastPlayedAt = System.currentTimeMillis(),
                    completed = fraction >= completionThreshold,
                ),
            )
        }

    override suspend fun removeFromHistory(videoId: String) = withContext(dispatchers.io) {
        historyDao.delete(videoId)
    }

    override suspend fun clearHistory() = withContext(dispatchers.io) {
        historyDao.clearAll()
    }

    override suspend fun getProgress(videoId: String): VideoProgress? = withContext(dispatchers.io) {
        historyDao.get(videoId)?.let { entity ->
            VideoProgress(
                positionMillis = entity.positionMillis,
                durationMillis = entity.durationMillis,
                fractionWatched = if (entity.durationMillis > 0) entity.positionMillis.toFloat() / entity.durationMillis else 0f,
                isCompleted = entity.completed,
            )
        }
    }

    private fun HistoryEntity.toEntry() = HistoryEntry(
        videoId = videoId,
        progress = VideoProgress(
            positionMillis = positionMillis,
            durationMillis = durationMillis,
            fractionWatched = if (durationMillis > 0) positionMillis.toFloat() / durationMillis else 0f,
            isCompleted = completed,
        ),
        lastPlayedAt = lastPlayedAt,
    )
}
