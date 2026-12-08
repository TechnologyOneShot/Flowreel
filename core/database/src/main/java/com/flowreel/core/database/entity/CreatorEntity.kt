package com.flowreel.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "creators", indices = [Index(value = ["fetchedAt"])])
data class CreatorEntity(
    @PrimaryKey val id: String,
    val name: String,
    val avatarUrl: String,
    val bannerUrl: String?,
    val subscriberCount: Long,
    val verified: Boolean,
    val description: String,
    val isSubscribed: Boolean,
    val fetchedAt: Long,
)
