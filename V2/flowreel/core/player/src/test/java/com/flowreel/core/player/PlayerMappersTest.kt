package com.flowreel.core.player

import androidx.media3.common.Player
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlayerMappersTest {

    @Test
    fun `STATE_READY with playWhenReady true maps to PLAYING`() {
        assertThat(Player.STATE_READY.toPlayerState(playWhenReady = true)).isEqualTo(PlayerState.PLAYING)
    }

    @Test
    fun `STATE_READY with playWhenReady false maps to PAUSED`() {
        assertThat(Player.STATE_READY.toPlayerState(playWhenReady = false)).isEqualTo(PlayerState.PAUSED)
    }

    @Test
    fun `STATE_BUFFERING maps to BUFFERING regardless of playWhenReady`() {
        assertThat(Player.STATE_BUFFERING.toPlayerState(playWhenReady = true)).isEqualTo(PlayerState.BUFFERING)
        assertThat(Player.STATE_BUFFERING.toPlayerState(playWhenReady = false)).isEqualTo(PlayerState.BUFFERING)
    }

    @Test
    fun `STATE_ENDED maps to ENDED`() {
        assertThat(Player.STATE_ENDED.toPlayerState(playWhenReady = true)).isEqualTo(PlayerState.ENDED)
    }

    @Test
    fun `repeat modes map to the correct Media3 constants`() {
        assertThat(RepeatMode.OFF.toMedia3RepeatMode()).isEqualTo(Player.REPEAT_MODE_OFF)
        assertThat(RepeatMode.ONE.toMedia3RepeatMode()).isEqualTo(Player.REPEAT_MODE_ONE)
        assertThat(RepeatMode.ALL.toMedia3RepeatMode()).isEqualTo(Player.REPEAT_MODE_ALL)
    }
}
