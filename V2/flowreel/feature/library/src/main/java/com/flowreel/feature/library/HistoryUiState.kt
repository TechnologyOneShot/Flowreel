package com.flowreel.feature.library

import com.flowreel.core.model.Video
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class HistoryUiState(
    val groups: List<HistoryGroup> = emptyList(),
    val isLoading: Boolean = true,
)

data class HistoryGroup(val label: String, val videos: List<Video>)

/**
 * Section 52 — groups history by recency the way most video apps do: named
 * buckets for the very recent past, calendar months beyond that. Uses
 * [Calendar]/[SimpleDateFormat] rather than `java.time` since minSdk 24
 * predates `java.time`'s availability without enabling core library
 * desugaring, which this project hasn't configured (nothing else needed it
 * yet) — see ARCHITECTURE.md if that changes.
 */
internal fun groupLabelFor(timestampMillis: Long, now: Long = System.currentTimeMillis()): String {
    val startOfToday = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val startOfYesterday = startOfToday - DAY_MILLIS
    val startOfWeek = startOfToday - 7 * DAY_MILLIS

    return when {
        timestampMillis >= startOfToday -> "Today"
        timestampMillis >= startOfYesterday -> "Yesterday"
        timestampMillis >= startOfWeek -> "This week"
        else -> SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(timestampMillis)
    }
}

private const val DAY_MILLIS = 24L * 60 * 60 * 1000
