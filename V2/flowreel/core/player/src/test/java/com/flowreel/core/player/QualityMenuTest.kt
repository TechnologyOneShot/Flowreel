package com.flowreel.core.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QualityMenuTest {

    @Test
    fun `the menu is Auto plus the heights the stream offers, tallest first`() {
        val o = QualityMenu.options(listOf(360, 1080, 720, 480))
        assertThat(o.map { it.label }).containsExactly("Auto", "1080p", "720p", "480p", "360p").inOrder()
        assertThat(o.first().maxHeight).isNull()
        assertThat(o[1].maxHeight).isEqualTo(1080)
    }

    @Test
    fun `duplicate heights, as in several bitrates of one size, appear once`() {
        assertThat(QualityMenu.options(listOf(720, 720, 480, 480, 720)).map { it.label }).containsExactly("Auto", "720p", "480p").inOrder()
    }

    @Test
    fun `a stream with one quality offers no menu`() {
        assertThat(QualityMenu.options(emptyList())).isEmpty()
        assertThat(QualityMenu.options(listOf(720))).isEmpty()
        assertThat(QualityMenu.options(listOf(720, 720))).isEmpty()
    }

    @Test
    fun `nonsense heights are ignored`() {
        assertThat(QualityMenu.options(listOf(0, -1, 50, 720, 480)).map { it.label }).containsExactly("Auto", "720p", "480p").inOrder()
        assertThat(QualityMenu.options(listOf(0, 720))).isEmpty()
    }

    @Test
    fun `no cap selects Auto`() {
        assertThat(QualityMenu.selectedHeight(QualityMenu.options(listOf(1080, 720, 480)), null)).isNull()
    }

    @Test
    fun `a cap on the menu selects exactly that row`() {
        assertThat(QualityMenu.selectedHeight(QualityMenu.options(listOf(1080, 720, 480)), 720)).isEqualTo(720)
    }

    @Test
    fun `a cap between rows selects the tallest row that still fits, and a cap below all rows the lowest`() {
        val o = QualityMenu.options(listOf(1080, 720, 480))
        assertThat(QualityMenu.selectedHeight(o, 900)).isEqualTo(720)
        assertThat(QualityMenu.selectedHeight(o, 100)).isEqualTo(480)
        assertThat(QualityMenu.selectedHeight(o, 5000)).isEqualTo(1080)
    }

    @Test
    fun `labels read as the usual p-numbers`() {
        assertThat(QualityMenu.label(null)).isEqualTo("Auto")
        assertThat(QualityMenu.label(1080)).isEqualTo("1080p")
    }
}
