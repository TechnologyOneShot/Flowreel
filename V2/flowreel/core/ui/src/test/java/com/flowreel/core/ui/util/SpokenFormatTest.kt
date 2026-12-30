package com.flowreel.core.ui.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class SpokenFormatTest {
    @Test fun `zero is spoken, not left empty`() = assertThat(formatSpokenDuration(0.seconds)).isEqualTo("0 seconds")
    @Test fun `singular units`() = assertThat(formatSpokenDuration(1.seconds)).isEqualTo("1 second")
    @Test fun `minutes and seconds`() = assertThat(formatSpokenDuration(65.seconds)).isEqualTo("1 minute, 5 seconds")
    @Test fun `zero components are skipped`() {
        assertThat(formatSpokenDuration(120.seconds)).isEqualTo("2 minutes")
        assertThat(formatSpokenDuration(3600.seconds)).isEqualTo("1 hour")
    }
    @Test fun `hours minutes and seconds`() = assertThat(formatSpokenDuration(3725.seconds)).isEqualTo("1 hour, 2 minutes, 5 seconds")
    @Test fun `a negative duration never produces nonsense`() = assertThat(formatSpokenDuration((-5).seconds)).isEqualTo("0 seconds")
}
