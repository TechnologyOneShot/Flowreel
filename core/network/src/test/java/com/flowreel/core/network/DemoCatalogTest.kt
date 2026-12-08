package com.flowreel.core.network

import com.flowreel.core.network.demo.DemoCatalog
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The catalogue is data, and data rots quietly: these pin the properties the rest of the app relies on. */
class DemoCatalogTest {

    // The names of com.flowreel.core.model.VideoCategory (this module can't depend on :core:model).
    private val categories = setOf("TRENDING", "MUSIC", "GAMING", "NEWS", "SPORTS", "LEARNING", "ENTERTAINMENT", "TECHNOLOGY", "OTHER")

    @Test
    fun `ids are unique and every creator exists`() {
        assertThat(DemoCatalog.videos.map { it.id }).containsNoDuplicates()
        assertThat(DemoCatalog.creators.map { it.id }).containsNoDuplicates()
        val creatorIds = DemoCatalog.creators.map { it.id }.toSet()
        assertThat(DemoCatalog.videos.all { it.creatorId in creatorIds }).isTrue()
    }

    @Test
    fun `every video can be played and has a real category`() {
        for (video in DemoCatalog.videos) {
            assertThat(video.streamCandidates).isNotEmpty()
            assertThat(video.durationMillis).isGreaterThan(0)
            assertThat(video.category).isIn(categories)
            assertThat(video.title).isNotEmpty()
        }
    }

    @Test
    fun `at least three clips are bundled, so something always plays offline`() {
        val local = DemoCatalog.videos.filter { it.isLocal }
        assertThat(local.size).isAtLeast(3)
        for (video in local) {
            assertThat(video.streamCandidates.single()).startsWith("asset:///demo/clip_")
            assertThat(video.thumbnailUrl).startsWith("file:///android_asset/demo/thumb_")
        }
    }

    @Test
    fun `remote samples are served over https only`() {
        // The app refuses cleartext (network_security_config), so an http:// sample would just fail.
        val remote = DemoCatalog.videos.filterNot { it.isLocal }
        assertThat(remote).isNotEmpty()
        assertThat(remote.flatMap { it.streamCandidates + it.thumbnailUrl }.all { it.startsWith("https://") }).isTrue()
    }

    @Test
    fun `every Home category chip has something under it`() {
        val shown = DemoCatalog.videos.map { it.category }.toSet()
        for (chip in listOf("MUSIC", "GAMING", "NEWS", "SPORTS", "LEARNING", "ENTERTAINMENT", "TECHNOLOGY")) {
            assertThat(shown).contains(chip)
        }
    }
}
