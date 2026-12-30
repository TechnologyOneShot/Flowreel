package com.flowreel.core.player.pip

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

/**
 * Each "screen" is just an object: PipSupport only compares owners by identity. The sequences below are the
 * real order of events on the back stack, including the one that used to break PiP.
 */
class PipSupportTest {

    private class Screen(val name: String)

    private val a = Screen("A")
    private val b = Screen("B")
    private val c = Screen("C")

    @Test
    fun `a claim for a PiP-capable video makes PiP eligible with that aspect ratio`() {
        val pip = PipSupport()

        pip.claim(a, eligible = true, aspectRatioWidth = 4, aspectRatioHeight = 3)

        assertThat(pip.eligibility.value).isEqualTo(PipEligibility(true, 4, 3))
        assertThat(pip.currentOwner === a).isTrue()
    }

    @Test
    fun `a claim for a video that forbids PiP is not eligible but still owns the slot`() {
        val pip = PipSupport()

        pip.claim(a, eligible = false)

        assertThat(pip.eligibility.value.isEligible).isFalse()
        assertThat(pip.currentOwner === a).isTrue()
    }

    @Test
    fun `the owner can release, which clears eligibility and ownership`() {
        val pip = PipSupport()
        pip.claim(a, eligible = true)

        assertThat(pip.release(a)).isTrue()

        assertThat(pip.eligibility.value.isEligible).isFalse()
        assertThat(pip.currentOwner).isNull()
    }

    @Test
    fun `a stale screen cannot clear the eligibility of the screen that replaced it`() {
        val pip = PipSupport()
        pip.claim(a, eligible = true)
        pip.claim(b, eligible = true)

        assertThat(pip.release(a)).isFalse() // A is stale

        assertThat(pip.eligibility.value.isEligible).isTrue()
        assertThat(pip.currentOwner === b).isTrue()
    }

    @Test
    fun `open A, go to B, come back to A, then B's ViewModel is cleared late - A stays eligible`() {
        // This is the real order of events, and the original bug:
        val pip = PipSupport()
        pip.claim(a, eligible = true)          // A resumed with a PiP-capable video
        pip.release(a)                         // navigate to B: A pauses
        pip.claim(b, eligible = true)          // B resumed
        pip.release(b)                         // back to A: B pauses
        pip.claim(a, eligible = true)          // A resumes
        val cleared = pip.release(b)           // B's ViewModel.onCleared() runs AFTER A resumed

        assertThat(cleared).isFalse()
        assertThat(pip.eligibility.value.isEligible).isTrue()   // used to be false: PiP was dead for A
        assertThat(pip.currentOwner === a).isTrue()
    }

    @Test
    fun `triggering PiP reads the active screen's eligibility`() {
        val pip = PipSupport()
        pip.claim(a, eligible = true)
        pip.claim(b, eligible = false)         // B's video forbids PiP

        assertThat(pip.eligibility.value.isEligible).isFalse()
        pip.release(a)                         // a late release from the stale A
        assertThat(pip.eligibility.value.isEligible).isFalse()   // A must not re-enable it either
    }

    @Test
    fun `rapid navigation across several screens leaves only the last one in charge`() {
        val pip = PipSupport()
        val screens = List(50) { Screen("S$it") }

        screens.forEach { pip.claim(it, eligible = true) }
        screens.dropLast(1).forEach { pip.release(it) }   // every earlier screen is cleared late

        assertThat(pip.currentOwner === screens.last()).isTrue()
        assertThat(pip.eligibility.value.isEligible).isTrue()
    }

    @Test
    fun `closing the active screen switches PiP off`() {
        val pip = PipSupport()
        pip.claim(a, eligible = true)
        pip.claim(b, eligible = true)

        pip.release(b)

        assertThat(pip.eligibility.value.isEligible).isFalse()
        assertThat(pip.currentOwner).isNull()
    }

    @Test
    fun `releasing twice is harmless and the second call reports no change`() {
        val pip = PipSupport()
        pip.claim(a, eligible = true)

        assertThat(pip.release(a)).isTrue()
        assertThat(pip.release(a)).isFalse()
    }

    @Test
    fun `backgrounding then foregrounding the same screen restores eligibility`() {
        val pip = PipSupport()
        pip.claim(a, eligible = true)
        pip.release(a)                         // ON_PAUSE
        assertThat(pip.eligibility.value.isEligible).isFalse()

        pip.claim(a, eligible = true)          // ON_RESUME

        assertThat(pip.eligibility.value.isEligible).isTrue()
    }

    @Test
    fun `the real PiP mode flag is independent of who owns eligibility`() {
        val pip = PipSupport()
        pip.claim(a, eligible = true)

        pip.setInPipMode(true)
        pip.release(a)

        assertThat(pip.isInPipMode.value).isTrue()
        pip.setInPipMode(false)
        assertThat(pip.isInPipMode.value).isFalse()
    }

    @Test
    fun `concurrent claims and releases never leave eligibility on without an owner`() {
        val pip = PipSupport()
        val start = CountDownLatch(1)
        val screens = listOf(a, b, c)
        val workers = screens.map { s ->
            thread {
                start.await()
                repeat(5_000) { if (it % 2 == 0) pip.claim(s, eligible = true) else pip.release(s) }
            }
        }
        start.countDown()
        workers.forEach { it.join() }

        // Invariant: eligible implies owned.
        if (pip.eligibility.value.isEligible) assertThat(pip.currentOwner).isNotNull()
    }
}
