package com.flowreel.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Section 17 — separated from [HistoryEntity] on purpose: this table is
 * written far more often (throttled resume checkpoints), while history is a
 * lower-frequency, user-visible log. Splitting them keeps the hot write path
 * small and avoids invalidating the larger history query on every tick.
 */
@Entity(tableName = "playback_positions", indices = [Index(value = ["updatedAt"])])
data class PlaybackPositionEntity(
    @PrimaryKey val videoId: String,
    val positionMillis: Long,
    val durationMillis: Long,
    val updatedAt: Long,
)
