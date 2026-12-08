package com.flowreel.feature.downloads

import com.flowreel.core.model.DownloadItem
import com.flowreel.core.model.DownloadState
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Locale

/**
 * Phase 7D.6 audit of the (reconstructed) download UI rules. These ADD to DownloadsUiStateTest; none of that
 * file's expectations were changed.
 */
class DownloadsUiStateEdgeCaseTest {

    private lateinit var saved: Locale

    @Before fun pinLocale() { saved = Locale.getDefault(); Locale.setDefault(Locale.US) }
    @After fun restoreLocale() = Locale.setDefault(saved)

    private fun item(state: DownloadState = DownloadState.DOWNLOADING, bytes: Long = 0, total: Long = 0, expiresAt: Long? = null) =
        DownloadItem(
            id = "d", videoId = "v", title = "t", creatorName = "c", thumbnailUrl = "", quality = "Q720P", state = state,
            bytesDownloaded = bytes, totalBytes = total, localFileUri = null, mimeType = "video/mp4",
            createdAt = 0, expiresAt = expiresAt, checksum = null,
        )

    // ------------------------------------------------------------ the lifecycle states the brief names

    @Test
    fun `a download at 0 percent shows 0 and may be paused or cancelled`() {
        val d = item(DownloadState.DOWNLOADING, bytes = 0, total = 1_000)

        assertThat(d.progressFraction()).isEqualTo(0f)
        assertThat(d.state.availableActions()).containsExactly(DownloadAction.PAUSE, DownloadAction.CANCEL).inOrder()
    }

    @Test
    fun `a partial download shows its true fraction`() {
        assertThat(item(bytes = 250, total = 1_000).progressFraction()).isEqualTo(0.25f)
    }

    @Test
    fun `a complete download shows 100 percent and can only be deleted`() {
        val d = item(DownloadState.COMPLETED, bytes = 1_000, total = 1_000)

        assertThat(d.progressFraction()).isEqualTo(1f)
        assertThat(d.state.availableActions()).containsExactly(DownloadAction.DELETE)
    }

    @Test
    fun `a failed download keeps its progress and offers retry and delete`() {
        val d = item(DownloadState.FAILED, bytes = 400, total = 1_000)

        assertThat(d.progressFraction()).isEqualTo(0.4f)
        assertThat(d.state.availableActions()).containsExactly(DownloadAction.RETRY, DownloadAction.DELETE).inOrder()
    }

    @Test
    fun `an expired download reads Expired and offers retry, which re-downloads from scratch`() {
        val now = 1_000_000L
        val d = item(DownloadState.EXPIRED, bytes = 1_000, total = 1_000, expiresAt = now - 1)

        assertThat(formatExpiry(d.expiresAt, now)).isEqualTo("Expired")
        assertThat(d.state.availableActions()).containsExactly(DownloadAction.RETRY, DownloadAction.DELETE).inOrder()
    }

    @Test
    fun `a paused download offers resume and cancel and keeps its progress`() {
        val d = item(DownloadState.PAUSED, bytes = 300, total = 1_000)

        assertThat(d.progressFraction()).isEqualTo(0.3f)
        assertThat(d.state.availableActions()).containsExactly(DownloadAction.RESUME, DownloadAction.CANCEL).inOrder()
    }

    @Test
    fun `a completed row whose file vanished is marked FAILED and is then retryable`() {
        // The repository flips COMPLETED -> FAILED the moment it finds the file gone (getUsableLocalDownload); the
        // row must then offer a way out.
        val d = item(DownloadState.FAILED, bytes = 1_000, total = 1_000)

        assertThat(d.state.availableActions()).contains(DownloadAction.RETRY)
    }

    @Test
    fun `delete is only offered once nothing is running`() {
        for (s in listOf(DownloadState.QUEUED, DownloadState.DOWNLOADING, DownloadState.PAUSED)) {
            assertThat(s.availableActions()).doesNotContain(DownloadAction.DELETE)   // cancel first
        }
        for (s in listOf(DownloadState.COMPLETED, DownloadState.FAILED, DownloadState.EXPIRED, DownloadState.CANCELED)) {
            assertThat(s.availableActions()).contains(DownloadAction.DELETE)
        }
    }

    @Test
    fun `every state offers at least one action, never a duplicate, and never pause together with resume`() {
        for (s in DownloadState.values()) {
            val a = s.availableActions()
            assertThat(a).isNotEmpty()
            assertThat(a).containsNoDuplicates()
            assertThat(a.containsAll(listOf(DownloadAction.PAUSE, DownloadAction.RESUME))).isFalse()
        }
    }

    // ------------------------------------------------------------ invalid and extreme progress values

    @Test
    fun `progress is never negative, never above 1, and never NaN or infinite`() {
        val cases = listOf(
            item(bytes = -50, total = 100), item(bytes = 500, total = 100), item(bytes = 0, total = 0),
            item(bytes = 5, total = -1), item(bytes = Long.MAX_VALUE, total = 1), item(bytes = Long.MAX_VALUE, total = Long.MAX_VALUE),
            item(bytes = Long.MIN_VALUE, total = 10),
        )
        for (c in cases) {
            val p = c.progressFraction()
            if (p != null) {
                assertThat(p.isNaN()).isFalse()
                assertThat(p.isInfinite()).isFalse()
                assertThat(p).isAtLeast(0f)
                assertThat(p).isAtMost(1f)
            }
        }
        assertThat(item(bytes = -50, total = 100).progressFraction()).isEqualTo(0f)
        assertThat(item(bytes = 5, total = -1).progressFraction()).isNull()        // unknown total: no fake bar
    }

    @Test
    fun `an unknown total never reads as a size of zero or a negative size`() {
        assertThat(item(DownloadState.COMPLETED, bytes = 500, total = -1).sizeBytes()).isEqualTo(500L)
        assertThat(item(DownloadState.COMPLETED, bytes = 500, total = 0).sizeBytes()).isEqualTo(500L)
        assertThat(item(DownloadState.COMPLETED, bytes = 0, total = -1).sizeBytes()).isEqualTo(0L)
        assertThat(item(bytes = 100, total = 1_000).sizeBytes()).isEqualTo(1_000L)
        assertThat(item(bytes = 1_200, total = 1_000).sizeBytes()).isEqualTo(1_200L)
    }

    // ------------------------------------------------------------ byte formatting

    @Test
    fun `byte formatting rounds across unit boundaries instead of printing 1024`() {
        assertThat(formatBytes(1_048_575)).isEqualTo("1.0 MB")                       // was "1024.0 KB"
        assertThat(formatBytes(1_073_741_823)).isEqualTo("1.0 GB")                   // was "1024.0 MB"
        assertThat(formatBytes(1024L * 1024 * 1024 * 1024 - 1)).isEqualTo("1.0 TB")
        // 99.95 KB = 102,348.8 bytes is where one decimal tips over to 100, and from 100 up no decimals are shown:
        assertThat(formatBytes(102_348)).isEqualTo("99.9 KB")                        // 99.9492 -> 99.9
        assertThat(formatBytes(102_349)).isEqualTo("100 KB")                         // 99.9502 -> 100
    }

    @Test
    fun `byte formatting handles the extremes without overflow`() {
        assertThat(formatBytes(0)).isEqualTo("0 B")
        assertThat(formatBytes(1_023)).isEqualTo("1023 B")
        assertThat(formatBytes(1_024)).isEqualTo("1.0 KB")
        assertThat(formatBytes(-1)).isEqualTo("0 B")
        assertThat(formatBytes(Long.MIN_VALUE)).isEqualTo("0 B")
        assertThat(formatBytes(Long.MAX_VALUE)).isEqualTo("8388608 TB")              // 8 EiB, in the largest unit we print
    }

    // ------------------------------------------------------------ expiry

    @Test
    fun `expiry reads correctly at every boundary`() {
        val now = 10_000_000L
        val hour = 3_600_000L
        val day = 24 * hour
        assertThat(formatExpiry(now, now)).isEqualTo("Expired")                       // exactly now
        assertThat(formatExpiry(now + 1, now)).isEqualTo("Expires soon")
        assertThat(formatExpiry(now + hour - 1, now)).isEqualTo("Expires soon")
        assertThat(formatExpiry(now + hour, now)).isEqualTo("Expires in 1 hr")
        assertThat(formatExpiry(now + day - 1, now)).isEqualTo("Expires in 23 hr")
        assertThat(formatExpiry(now + day, now)).isEqualTo("Expires in 1 d")
    }

    @Test
    fun `expiry never overflows, whether far in the future or far in the past`() {
        val now = 1_700_000_000_000L
        assertThat(formatExpiry(Long.MIN_VALUE, now)).isEqualTo("Expired")            // the subtraction used to wrap positive
        assertThat(formatExpiry(Long.MAX_VALUE, now)).startsWith("Expires in ")
    }
}
