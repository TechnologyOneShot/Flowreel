package com.flowreel.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Section 52 — one row per video ever watched; write throttling is the repository's job, not this table's. */
@Entity(tableName = "history", indices = [Index(value = ["videoId"]), Index(value = ["lastPlayedAt"])])
data class HistoryEntity(
    @PrimaryKey val videoId: String,
    val positionMillis: Long,
    val durationMillis: Long,
    val lastPlayedAt: Long,
    val completed: Boolean,
)
