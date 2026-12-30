package com.flowreel.core.download

/**
 * The worker's size arithmetic, as pure functions so the edge cases can be tested without a network or WorkManager.
 *
 * Why it exists: OkHttp reports an UNKNOWN body length as `-1`. The worker used to compute
 * `startOffset + contentLength`, so a fresh download of unknown length recorded a total of `-1` (the row then
 * showed "0 B"), and a RESUMED one recorded `startOffset - 1` — a positive number, so the progress bar drew a
 * convincing and false 100%.
 */
internal object DownloadSizes {

    /** Length the finished file will have, or `0` meaning "not announced". Saturates instead of overflowing. */
    fun expectedTotal(startOffset: Long, contentLength: Long): Long = when {
        contentLength < 0L -> 0L
        contentLength > Long.MAX_VALUE - startOffset -> Long.MAX_VALUE
        else -> startOffset + contentLength
    }

    /** What to record when the stream ends: the announced total, or — if none was announced — what really arrived. */
    fun finalTotal(announcedTotal: Long, receivedBytes: Long): Long =
        if (announcedTotal > 0L) announcedTotal else receivedBytes

    /**
     * `true` if the stream ended on its own before the announced total arrived. A stop (the user paused) is not
     * "early"; a total that was never announced cannot be short.
     */
    fun endedEarly(announcedTotal: Long, receivedBytes: Long, stopped: Boolean): Boolean =
        !stopped && announcedTotal > 0L && receivedBytes < announcedTotal
}
