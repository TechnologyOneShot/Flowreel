package com.flowreel.feature.watch

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FullscreenModelTest {

    @Test
    fun `it starts out of fullscreen`() {
        assertThat(FullscreenModel().isFullscreen.value).isFalse()
    }

    @Test
    fun `enter and exit are explicit and idempotent`() {
        val m = FullscreenModel()

        m.enter(); m.enter()
        assertThat(m.isFullscreen.value).isTrue()

        m.exit(); m.exit()                       // Back pressed twice must not "re-enter"
        assertThat(m.isFullscreen.value).isFalse()
    }

    @Test
    fun `the button toggles between the two states`() {
        val m = FullscreenModel()

        m.toggle()
        assertThat(m.isFullscreen.value).isTrue()
        m.toggle()
        assertThat(m.isFullscreen.value).isFalse()
    }

    @Test
    fun `the state is held by the model, so a rotation that rebuilds the UI cannot lose it`() {
        // The UI is a pure function of this state; "rotating" is reading it again from the same instance.
        val m = FullscreenModel()
        m.enter()

        val afterRotation = m.isFullscreen.value

        assertThat(afterRotation).isTrue()
    }
}
