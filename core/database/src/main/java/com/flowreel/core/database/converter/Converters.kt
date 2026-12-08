package com.flowreel.core.database.converter

import androidx.room.TypeConverter

/**
 * Kept intentionally minimal (Section 20 — prefer relational columns over
 * blobs). This exists only for small, fixed-vocabulary lists (e.g. available
 * quality tiers) where a normalized child table would be overkill.
 */
class Converters {
    @TypeConverter
    fun fromCsv(value: String?): List<String> = value?.takeIf { it.isNotBlank() }?.split(",") ?: emptyList()

    @TypeConverter
    fun toCsv(list: List<String>?): String = list?.joinToString(",") ?: ""
}
