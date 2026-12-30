package com.flowreel.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "watch_later", indices = [Index(value = ["addedAt"])])
data class WatchLaterEntity(
    @PrimaryKey val videoId: String,
    val addedAt: Long,
)
