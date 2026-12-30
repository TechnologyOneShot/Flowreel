package com.flowreel.core.download

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DownloadSizesTest {

    @Test
    fun `a fresh download of announced length expects exactly that length`() {
        assertThat(DownloadSizes.expectedTotal(startOffset = 0, contentLength = 1_000)).isEqualTo(1_000L)
    }

    @Test
    fun `a resumed download expects the offset plus the remaining length`() {
        assertThat(DownloadSizes.expectedTotal(startOffset = 400, contentLength = 600)).isEqualTo(1_000L)
    }

    @Test
    fun `an unknown length is recorded as not-announced, never as -1 or offset minus 1`() {
        assertThat(DownloadSizes.expectedTotal(startOffset = 0, contentLength = -1)).isEqualTo(0L)
        // The old arithmetic gave 399 here: positive, so the bar showed a false ~100%.
        assertThat(DownloadSizes.expectedTotal(startOffset = 400, contentLength = -1)).isEqualTo(0L)
    }

    @Test
    fun `the sum saturates instead of overflowing`() {
        assertThat(DownloadSizes.expectedTotal(startOffset = Long.MAX_VALUE - 1, contentLength = 10)).isEqualTo(Long.MAX_VALUE)
        assertThat(DownloadSizes.expectedTotal(startOffset = 0, contentLength = Long.MAX_VALUE)).isEqualTo(Long.MAX_VALUE)
    }

    @Test
    fun `when no total was announced the final total is what actually arrived`() {
        assertThat(DownloadSizes.finalTotal(announcedTotal = 0, receivedBytes = 777)).isEqualTo(777L)
        assertThat(DownloadSizes.finalTotal(announcedTotal = 1_000, receivedBytes = 1_000)).isEqualTo(1_000L)
    }

    @Test
    fun `a stream that ends short of the announced total is flagged as ended early`() {
        assertThat(DownloadSizes.endedEarly(announcedTotal = 1_000, receivedBytes = 999, stopped = false)).isTrue()
    }

    @Test
    fun `a complete stream, a user pause, and an unannounced length are not ended early`() {
        assertThat(DownloadSizes.endedEarly(1_000, 1_000, stopped = false)).isFalse()
        assertThat(DownloadSizes.endedEarly(1_000, 300, stopped = true)).isFalse()     // a pause stops mid-way on purpose
        assertThat(DownloadSizes.endedEarly(0, 300, stopped = false)).isFalse()        // nothing to compare against
    }
}
