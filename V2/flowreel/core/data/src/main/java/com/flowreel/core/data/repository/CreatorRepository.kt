package com.flowreel.core.data.repository

import androidx.paging.PagingData
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.model.Creator
import com.flowreel.core.model.Video
import kotlinx.coroutines.flow.Flow

/**
 * Phase 1 declared this with a non-paged `getCreatorVideos(): List<Video>`;
 * a creator's catalogue is exactly the kind of endless list Paging 3 is for,
 * so that became [creatorVideosPaged] (the same correction Search got in
 * Phase 2).
 */
interface CreatorRepository {
    fun observeCreator(creatorId: String): Flow<Creator?>

    /** Network-first, falling back to the cached copy when offline. */
    suspend fun getCreator(creatorId: String): DataResult<Creator>

    fun creatorVideosPaged(creatorId: String): Flow<PagingData<Video>>

    /** Latest uploads from everyone the signed-in user follows. Requires sign-in. */
    fun subscriptionFeedPaged(): Flow<PagingData<Video>>

    suspend fun setSubscribed(creatorId: String, isSubscribed: Boolean): DataResult<Unit>

    fun observeSubscriptions(): Flow<List<Creator>>
}
