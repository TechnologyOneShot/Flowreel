package com.flowreel.core.download

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FilenameSanitizerTest {

    @Test
    fun `builds the expected creator dash title pattern`() {
        val name = FilenameSanitizer.buildSafeFileName("Kurzgesagt", "Why Gravity Is Not a Force", "mp4")
        assertThat(name).isEqualTo("Kurzgesagt - Why Gravity Is Not a Force.mp4")
    }

    @Test
    fun `strips path traversal sequences`() {
        val name = FilenameSanitizer.buildSafeFileName("../../etc", "passwd", "mp4")
        assertThat(name).doesNotContain("..")
        assertThat(name).doesNotContain("/")
    }

    @Test
    fun `strips reserved filesystem characters`() {
        val name = FilenameSanitizer.buildSafeFileName("Creator: Name", "Title <with> \"quotes\" | pipes?", "mp4")
        for (reserved in listOf('<', '>', ':', '"', '|', '?', '*')) {
            assertThat(name).doesNotContain(reserved.toString())
        }
    }

    @Test
    fun `never produces an empty segment`() {
        val name = FilenameSanitizer.buildSafeFileName("", "", "mp4")
        assertThat(name).isEqualTo("video - video.mp4")
    }

    @Test
    fun `sanitizes and defaults a blank extension`() {
        val name = FilenameSanitizer.buildSafeFileName("Creator", "Title", "  ")
        assertThat(name).isEqualTo("Creator - Title.mp4")
    }

    @Test
    fun `is deterministic so resume can find its partial file again`() {
        val a = FilenameSanitizer.buildSafeFileName("Creator", "Some: Title?", "mp4")
        val b = FilenameSanitizer.buildSafeFileName("Creator", "Some: Title?", "mp4")
        assertThat(a).isEqualTo(b)
    }
}
