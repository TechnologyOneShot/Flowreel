package com.flowreel.feature.downloads

import com.flowreel.core.model.DownloadItem
import com.flowreel.core.model.DownloadState
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import java.util.Locale

class DownloadsUiStateTest {

    // formatBytes deliberately formats with the user's locale ("1.0" vs
    // "1,0"); pin one so the assertions don't depend on the CI machine's.
    @Before
    fun pinLocale() = Locale.setDefault(Locale.US)

    private fun item(bytes: Long, total: Long) = DownloadItem(
        id = "v1", videoId = "v1", title = "t", creatorName = "c", thumbnailUrl = "", quality = "Q720P",
        state = DownloadState.DOWNLOADING, bytesDownloaded = bytes, totalBytes = total,
        localFileUri = null, mimeType = "video/mp4", createdAt = 0L, expiresAt = null, checksum = null,
    )

    @Test
    fun `progress is null until the total size is known`() {
        assertThat(item(bytes = 500, total = 0).progressFraction()).isNull()
    }

    @Test
    fun `progress is the downloaded fraction and never exceeds 1`() {
        assertThat(item(bytes = 50, total = 200).progressFraction()).isEqualTo(0.25f)
        assertThat(item(bytes = 300, total = 200).progressFraction()).isEqualTo(1f)
    }

    @Test
    fun `completed downloads can only be deleted`() {
        assertThat(DownloadState.COMPLETED.availableActions()).containsExactly(DownloadAction.DELETE)
    }

    @Test
    fun `an active download offers pause and cancel but never resume`() {
        assertThat(DownloadState.DOWNLOADING.availableActions())
            .containsExactly(DownloadAction.PAUSE, DownloadAction.CANCEL).inOrder()
    }

    @Test
    fun `paused downloads offer resume`() {
        assertThat(DownloadState.PAUSED.availableActions()).contains(DownloadAction.RESUME)
    }

    @Test
    fun `failed and expired downloads offer retry`() {
        assertThat(DownloadState.FAILED.availableActions()).contains(DownloadAction.RETRY)
        assertThat(DownloadState.EXPIRED.availableActions()).contains(DownloadAction.RETRY)
    }

    @Test
    fun `byte formatting uses binary units`() {
        assertThat(formatBytes(512)).isEqualTo("512 B")
        assertThat(formatBytes(1024 * 1024)).isEqualTo("1.0 MB")
        assertThat(formatBytes(150L * 1024 * 1024)).isEqualTo("150 MB")
    }

    @Test
    fun `expiry is null when the download never expires`() {
        assertThat(formatExpiry(null)).isNull()
    }

    @Test
    fun `expiry reads in days, hours, soon, and expired`() {
        val now = 1_000_000_000L
        val hour = 60L * 60 * 1000
        assertThat(formatExpiry(now + 3 * 24 * hour + 5, now)).isEqualTo("Expires in 3 d")
        assertThat(formatExpiry(now + 5 * hour + 5, now)).isEqualTo("Expires in 5 hr")
        assertThat(formatExpiry(now + hour / 2, now)).isEqualTo("Expires soon")
        assertThat(formatExpiry(now - 1, now)).isEqualTo("Expired")
    }
}
