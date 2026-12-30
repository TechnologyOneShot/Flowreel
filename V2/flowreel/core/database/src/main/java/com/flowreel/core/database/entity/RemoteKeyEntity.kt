package com.flowreel.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One row per feed (e.g. "home_feed:ALL", "home_feed:MUSIC"). Added in Phase
 * 2 alongside the Paging 3 RemoteMediator that needs it — see
 * FlowreelDatabase's MIGRATION_1_2.
 */
@Entity(tableName = "remote_keys")
data class RemoteKeyEntity(
    @PrimaryKey val label: String,
    val nextPageToken: String?,
)
