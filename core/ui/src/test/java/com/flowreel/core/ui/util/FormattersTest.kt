package com.flowreel.core.ui.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class FormattersTest {

    @Test
    fun `duration under an hour omits the hour component`() {
        assertThat(formatDuration(65.seconds)).isEqualTo("1:05")
    }

    @Test
    fun `duration over an hour includes it without a leading zero`() {
        assertThat(formatDuration(3723.seconds)).isEqualTo("1:02:03")
    }

    @Test
    fun `compact count formats millions with one decimal`() {
        assertThat(formatCompactCount(1_234_000)).isEqualTo("1.2M")
    }

    @Test
    fun `compact count under a thousand is shown exactly`() {
        assertThat(formatCompactCount(842)).isEqualTo("842")
    }

    @Test
    fun `relative time under a minute reads just now`() {
        assertThat(formatRelativeTime(System.currentTimeMillis())).isEqualTo("just now")
    }

    @Test
    fun `relative time a few hours ago is in hours`() {
        val threeHoursAgo = System.currentTimeMillis() - 3 * 60 * 60 * 1000L
        assertThat(formatRelativeTime(threeHoursAgo)).isEqualTo("3 hr ago")
    }
}
