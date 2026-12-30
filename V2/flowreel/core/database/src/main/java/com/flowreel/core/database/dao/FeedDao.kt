package com.flowreel.core.database.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.flowreel.core.database.entity.VideoEntity
import com.flowreel.core.database.entity.VideoFeedEntryEntity

@Dao
interface FeedDao {
    @Query(
        """
        SELECT videos.* FROM videos
        INNER JOIN video_feed_entries ON videos.id = video_feed_entries.videoId
        WHERE video_feed_entries.feedLabel = :feedLabel
        ORDER BY video_feed_entries.sortOrder ASC
        """,
    )
    fun pagingSource(feedLabel: String): PagingSource<Int, VideoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntries(entries: List<VideoFeedEntryEntity>)

    @Query("DELETE FROM video_feed_entries WHERE feedLabel = :feedLabel")
    suspend fun clearFeed(feedLabel: String)

    @Query("SELECT MAX(sortOrder) FROM video_feed_entries WHERE feedLabel = :feedLabel")
    suspend fun getMaxSortOrder(feedLabel: String): Int?
}
