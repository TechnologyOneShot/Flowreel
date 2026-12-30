package com.flowreel.core.data.paging

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import androidx.room.withTransaction
import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.data.mapper.toEntity
import com.flowreel.core.database.FlowreelDatabase
import com.flowreel.core.database.entity.RemoteKeyEntity
import com.flowreel.core.database.entity.VideoEntity
import com.flowreel.core.database.entity.VideoFeedEntryEntity
import com.flowreel.core.model.VideoCategory
import com.flowreel.core.network.api.FlowreelApiService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

/**
 * Section 6/16/64 — the network+database Paging 3 pattern: results are
 * fetched from the backend, written into Room inside a single transaction
 * (so a crash mid-write can never leave the feed half-updated), and the UI's
 * [androidx.paging.PagingSource] reads exclusively from Room via
 * [com.flowreel.core.database.dao.FeedDao]. This is what makes the offline
 * cached feed state (Section 6/28) fall out naturally instead of needing
 * separate online/offline code paths.
 */
@OptIn(ExperimentalPagingApi::class)
class HomeFeedRemoteMediator(
    private val feedLabel: String,
    private val category: VideoCategory?,
    private val api: FlowreelApiService,
    private val database: FlowreelDatabase,
    private val dispatchers: DispatcherProvider,
) : RemoteMediator<Int, VideoEntity>() {

    override suspend fun load(loadType: LoadType, state: PagingState<Int, VideoEntity>): MediatorResult =
        withContext(dispatchers.io) {
            try {
                val pageToken = when (loadType) {
                    LoadType.REFRESH -> null
                    LoadType.PREPEND -> return@withContext MediatorResult.Success(endOfPaginationReached = true)
                    LoadType.APPEND -> {
                        val key = database.remoteKeyDao().getKey(feedLabel)
                        key?.nextPageToken ?: return@withContext MediatorResult.Success(endOfPaginationReached = true)
                    }
                }

                val response = api.getHomeFeed(
                    category = category?.name,
                    pageToken = pageToken,
                    pageSize = state.config.pageSize,
                )
                val fetchedAt = System.currentTimeMillis()
                val videos = response.items.map { it.toEntity(fetchedAt) }

                database.withTransaction {
                    if (loadType == LoadType.REFRESH) {
                        database.feedDao().clearFeed(feedLabel)
                        database.remoteKeyDao().deleteKey(feedLabel)
                    }
                    database.videoDao().upsertAll(videos)
                    val startOrder = (database.feedDao().getMaxSortOrder(feedLabel) ?: -1) + 1
                    val entries = videos.mapIndexed { index, video ->
                        VideoFeedEntryEntity(feedLabel = feedLabel, videoId = video.id, sortOrder = startOrder + index)
                    }
                    database.feedDao().upsertEntries(entries)
                    database.remoteKeyDao().upsert(RemoteKeyEntity(label = feedLabel, nextPageToken = response.nextPageToken))
                }

                MediatorResult.Success(endOfPaginationReached = response.nextPageToken == null)
            } catch (e: CancellationException) {
                throw e // Rule 14 — never swallow cancellation.
            } catch (e: Exception) {
                MediatorResult.Error(e)
            }
        }
}
