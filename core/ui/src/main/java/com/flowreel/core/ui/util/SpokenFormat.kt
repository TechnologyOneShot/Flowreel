package com.flowreel.core.ui.util

import kotlin.time.Duration

/**
 * What a screen reader should say for a duration: "1 hour, 2 minutes, 5 seconds".
 * The on-screen "1:02:05" is read as an ambiguous number ("one oh two oh five").
 */
fun formatSpokenDuration(duration: Duration): String {
    val total = duration.inWholeSeconds.coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    val parts = buildList {
        if (hours > 0) add(if (hours == 1L) "1 hour" else "$hours hours")
        if (minutes > 0) add(if (minutes == 1L) "1 minute" else "$minutes minutes")
        if (seconds > 0 || isEmpty()) add(if (seconds == 1L) "1 second" else "$seconds seconds")
    }
    return parts.joinToString(", ")
}
