package com.flowreel.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Section 20/54 — a local record of a *backend-authorized* download. Nothing
 * writes [state] = DOWNLOADING or COMPLETED without a prior authorization
 * response from `/downloads/{id}/authorization` — see DownloadRepositoryImpl
 * (Phase 5). [creatorName] and [quality] were added in Phase 5 — Section 30's
 * download list needs to show both, and Phase 1's original schema had
 * neither (schema v2 → v3, see Migrations.kt's MIGRATION_2_3).
 */
@Entity(tableName = "downloads", indices = [Index(value = ["videoId"]), Index(value = ["state"])])
data class DownloadEntity(
    @PrimaryKey val id: String,
    val videoId: String,
    val title: String,
    val creatorName: String,
    val thumbnailUrl: String,
    val quality: String,
    val state: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val localFileUri: String?,
    val mimeType: String,
    val createdAt: Long,
    val expiresAt: Long?,
    val checksum: String?,
)
