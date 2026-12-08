package com.flowreel.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.flowreel.core.database.entity.VideoEntity
import com.flowreel.core.database.entity.WatchLaterEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchLaterDao {
    @Query("SELECT * FROM watch_later ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<WatchLaterEntity>>

    // Section 53 — resolves the join to full video cards for the Watch
    // Later screen, the same join-query pattern FeedDao already uses.
    @Query(
        """
        SELECT videos.* FROM videos
        INNER JOIN watch_later ON videos.id = watch_later.videoId
        ORDER BY watch_later.addedAt DESC
        """,
    )
    fun observeAllVideos(): Flow<List<VideoEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM watch_later WHERE videoId = :videoId)")
    fun observeIsSaved(videoId: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(entry: WatchLaterEntity)

    @Query("DELETE FROM watch_later WHERE videoId = :videoId")
    suspend fun remove(videoId: String)
}
