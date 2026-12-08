package com.flowreel.feature.watch

import com.flowreel.core.player.PlayerState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The regression behind "Retry does nothing": a failed video counted as "already loaded". */
class PlaybackStartTest {

    @Test
    fun `a video that is not loaded yet needs starting`() {
        assertThat(needsPlaybackStart(currentMediaId = null, playerState = PlayerState.IDLE, videoId = "a")).isTrue()
        assertThat(needsPlaybackStart(currentMediaId = "other", playerState = PlayerState.PLAYING, videoId = "a")).isTrue()
    }

    @Test
    fun `the video that is already loaded is left alone, so leaving and returning does not restart it`() {
        for (state in listOf(PlayerState.PLAYING, PlayerState.PAUSED, PlayerState.BUFFERING, PlayerState.IDLE, PlayerState.ENDED)) {
            assertThat(needsPlaybackStart(currentMediaId = "a", playerState = state, videoId = "a")).isFalse()
        }
    }

    @Test
    fun `a video that failed is started again, which is what Retry needs`() {
        assertThat(needsPlaybackStart(currentMediaId = "a", playerState = PlayerState.ERROR, videoId = "a")).isTrue()
    }
}
