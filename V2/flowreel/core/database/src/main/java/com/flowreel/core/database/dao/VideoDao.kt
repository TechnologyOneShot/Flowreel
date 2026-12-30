package com.flowreel.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.flowreel.core.database.entity.VideoEntity
import kotlinx.coroutines.flow.Flow

/**
 * Phase 1 declared a `pagingSourceByCategory(category: String)` method here
 * as a forward-reference for Paging 3. Building the actual Home feed in
 * Phase 2 showed that shape doesn't work: a single video can belong to
 * several feeds (the "ALL" feed and a category feed) with a different
 * position in each, which a plain `category` column can't express. That
 * method has been replaced by [com.flowreel.core.database.dao.FeedDao] and
 * a `video_feed_entries` join table instead — see ARCHITECTURE.md.
 */
@Dao
interface VideoDao {
    @Query("SELECT * FROM videos WHERE id = :videoId")
    fun observe(videoId: String): Flow<VideoEntity?>

    @Query("SELECT * FROM videos WHERE id = :videoId")
    suspend fun getById(videoId: String): VideoEntity?

    @Query("SELECT * FROM videos WHERE id IN (:videoIds)")
    suspend fun getByIds(videoIds: List<String>): List<VideoEntity>

    // Section 6 — backs the Home feed's "Continue Watching" row: an updating
    // Flow so a fresh watch elsewhere updates the row without a manual refresh.
    @Query("SELECT * FROM videos WHERE id IN (:videoIds)")
    fun observeByIds(videoIds: List<String>): Flow<List<VideoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(video: VideoEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(videos: List<VideoEntity>)

    @Query("UPDATE videos SET isLiked = :isLiked WHERE id = :videoId")
    suspend fun setLiked(videoId: String, isLiked: Boolean)

    @Query("DELETE FROM videos WHERE fetchedAt < :olderThan")
    suspend fun deleteStaleCache(olderThan: Long)
}
