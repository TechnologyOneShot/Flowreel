package com.flowreel.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A single generic key/value table reserved for settings that would benefit
 * from relational querying alongside other tables. Most user preferences
 * (Section 31) live in DataStore instead — see :core:data's
 * SettingsRepositoryImpl — so this table stays empty of real rows until a
 * feature actually needs to JOIN a setting against other data, rather than
 * duplicating DataStore's job.
 */
@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val key: String,
    val value: String,
)
