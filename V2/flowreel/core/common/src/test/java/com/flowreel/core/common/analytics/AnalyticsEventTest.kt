package com.flowreel.core.common.analytics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The privacy guarantee is structural: these are the only things an event can carry. */
class AnalyticsEventTest {

    @Test
    fun `a screen view carries the route template and nothing else`() {
        val event = AnalyticsEvent.ScreenView("watch/{videoId}")

        assertThat(event.name).isEqualTo("screen_view")
        assertThat(event.params).containsExactly("route", "watch/{videoId}")
    }

    @Test
    fun `an unknown destination is reported as unknown rather than dropped or guessed`() {
        assertThat(AnalyticsEvent.ScreenView(null).params).containsExactly("route", "unknown")
    }

    @Test
    fun `outcome events carry only a success flag`() {
        assertThat(AnalyticsEvent.SignIn(true).params).containsExactly("success", "true")
        assertThat(AnalyticsEvent.DownloadFinished(false).params).containsExactly("success", "false")
    }

    @Test
    fun `the no-op implementations accept anything without effect`() {
        NoOpAnalytics().log(AnalyticsEvent.SignIn(true))
        NoOpCrashReporter().recordNonFatal(IllegalStateException("x"), "ctx")
    }
}
