package com.flowreel.feature.downloads

import com.flowreel.core.model.DownloadItem
import com.flowreel.core.model.DownloadState
import java.util.Locale

/**
 * Everything the Downloads screen decides, as plain functions, so it can be unit-tested without a
 * device and so the UI can never offer an action that makes no sense (Section 30/53).
 *
 * (This file lost its first half and its `package` line in a sandbox recovery during Phase 5 — which
 * made `:feature:downloads` impossible to compile. It was rebuilt in Phase 7C from `DownloadsUiStateTest`,
 * the callers in `DownloadsScreen`/`DownloadsViewModel`, and DOWNLOADS.md, which is why it holds the
 * UI-state class too; `formatExpiry` below survived untouched. It was found by a real compiler, not by review.)
 */

/**
 * What the Downloads screen shows. Built by [DownloadsViewModel] from three flows (the list, storage
 * used, the Wi-Fi-only setting); the all-defaults instance is the initial value, so [isLoading] starts
 * true and the screen shows nothing until the first real emission rather than flashing "No downloads".
 */
data class DownloadsUiState(
    val downloads: List<DownloadItem> = emptyList(),
    val totalUsedBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val wifiOnly: Boolean = true,
    val isLoading: Boolean = true,
)

/** Row actions. Public on purpose: it appears in the signatures of the screen's composables. */
enum class DownloadAction { PAUSE, RESUME, RETRY, CANCEL, DELETE }

/**
 * Which row actions a download in this state may offer. A finished download can only be deleted;
 * an active one can be paused or cancelled but never "resumed"; a paused one resumes; a failed or
 * expired one retries (DOWNLOADS.md: an expired file is deleted and fetched again).
 */
internal fun DownloadState.availableActions(): List<DownloadAction> = when (this) {
    DownloadState.QUEUED, DownloadState.DOWNLOADING -> listOf(DownloadAction.PAUSE, DownloadAction.CANCEL)
    DownloadState.PAUSED -> listOf(DownloadAction.RESUME, DownloadAction.CANCEL)
    DownloadState.FAILED, DownloadState.EXPIRED -> listOf(DownloadAction.RETRY, DownloadAction.DELETE)
    DownloadState.COMPLETED, DownloadState.CANCELED -> listOf(DownloadAction.DELETE)
}

/** `null` until the total size is known (a progress bar needs a denominator); never above 1. */
internal fun DownloadItem.progressFraction(): Float? =
    if (totalBytes <= 0L) null else (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)

/**
 * Binary units ("1.0 MB" is 1024 * 1024 bytes). Formatted with the user's locale on purpose
 * ("1.0" vs "1,0"); the test pins one. One decimal below 100, none above.
 */
internal fun formatBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    if (safe < 1024L) return "$safe B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = safe.toDouble()
    var unit = -1
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    // Rounding can carry a value up into the next unit: 1,048,575 B is 1023.999 KB, which "%.1f" would print as
    // "1024.0 KB". Decide on the ROUNDED number and promote instead.
    if (roundedForDisplay(value) >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    val shown = roundedForDisplay(value)
    val pattern = if (shown >= 100.0) "%.0f %s" else "%.1f %s"
    return String.format(Locale.getDefault(), pattern, value, units[unit])
}

/** What the formatter will actually show: no decimals from 100 up, one decimal below. */
private fun roundedForDisplay(value: Double): Double =
    if (value >= 100.0) Math.round(value).toDouble() else Math.round(value * 10.0) / 10.0

/**
 * The size to show for a row: the announced total if there is one, else what has arrived. A download whose server
 * never announced a length (or an old row that recorded `-1`) would otherwise read "0 B" when finished.
 */
internal fun DownloadItem.sizeBytes(): Long = maxOf(totalBytes, bytesDownloaded, 0L)

/**
 * Section 30 — the expiry indicator. `null` when the download never expires.
 * Coarse on purpose: "3 days" and "5 hours" are what someone deciding whether
 * to watch it tonight actually needs.
 */
internal fun formatExpiry(expiresAtMillis: Long?, nowMillis: Long = System.currentTimeMillis()): String? {
    if (expiresAtMillis == null) return null
    // Checked first so a far-past expiry cannot overflow the subtraction below into a huge positive "remaining".
    if (expiresAtMillis <= nowMillis) return "Expired"
    val remaining = expiresAtMillis - nowMillis
    val hourMillis = 60L * 60 * 1000
    val dayMillis = 24 * hourMillis
    return when {
        remaining <= 0 -> "Expired"
        remaining < hourMillis -> "Expires soon"
        remaining < dayMillis -> "Expires in ${remaining / hourMillis} hr"
        else -> "Expires in ${remaining / dayMillis} d"
    }
}
