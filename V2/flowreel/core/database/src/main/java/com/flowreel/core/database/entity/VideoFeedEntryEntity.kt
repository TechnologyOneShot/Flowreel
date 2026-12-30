package com.flowreel.core.database.entity

import androidx.room.Entity
import androidx.room.Index

/**
 * A single video can belong to several feeds at once (the "ALL" home feed
 * and a category feed, for instance) with a different position in each —
 * this join table is what lets Paging 3's RoomPagingSource know both the
 * membership AND the order for one specific feed, which a plain `category`
 * column on VideoEntity can't express. Added in Phase 2 — see
 * FlowreelDatabase's MIGRATION_1_2.
 */
@Entity(
    tableName = "video_feed_entries",
    primaryKeys = ["feedLabel", "videoId"],
    indices = [Index(value = ["feedLabel", "sortOrder"])],
)
data class VideoFeedEntryEntity(
    val feedLabel: String,
    val videoId: String,
    val sortOrder: Int,
)
