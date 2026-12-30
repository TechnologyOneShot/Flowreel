package com.flowreel.core.data.mapper

import com.flowreel.core.model.MediaProviderType
import com.flowreel.core.model.VideoCategory
import com.flowreel.core.model.VideoQuality
import com.flowreel.core.network.dto.PlaybackCapabilitiesDto
import com.flowreel.core.network.dto.VideoDto
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoMappersTest {

    private val dto = VideoDto(
        id = "v1",
        title = "Test video",
        description = "desc",
        thumbnailUrl = "https://example.com/t.jpg",
        durationMillis = 90_000,
        creatorId = "c1",
        creatorName = "Creator",
        creatorAvatarUrl = "https://example.com/a.jpg",
        viewCount = 100,
        likeCount = 10,
        publishedAt = 1_700_000_000_000,
        category = VideoCategory.MUSIC.name,
        providerType = MediaProviderType.FIRST_PARTY.name,
        capabilities = PlaybackCapabilitiesDto(
            streamOnly = false,
            backgroundPlaybackAllowed = true,
            pipAllowed = true,
            offlineAllowed = false,
            downloadToDeviceAllowed = false,
            captionsAvailable = true,
            availableQualities = listOf("Q720P", "Q1080P"),
            adsEnabled = false,
        ),
    )

    @Test
    fun `dto to entity to domain round-trips capability flags`() {
        val entity = dto.toEntity(fetchedAt = 123L)
        val domain = entity.toDomain()

        assertThat(domain.id).isEqualTo("v1")
        assertThat(domain.category).isEqualTo(VideoCategory.MUSIC)
        assertThat(domain.capabilities.backgroundPlaybackAllowed).isTrue()
        assertThat(domain.capabilities.offlineAllowed).isFalse()
        assertThat(domain.capabilities.availableQualities)
            .containsExactly(VideoQuality.Q720P, VideoQuality.Q1080P)
            .inOrder()
    }

    @Test
    fun `duration millis convert to Duration correctly`() {
        val entity = dto.toEntity(fetchedAt = 0L)
        val domain = entity.toDomain()
        assertThat(domain.duration.inWholeMilliseconds).isEqualTo(90_000)
    }

    @Test
    fun `unknown category falls back to OTHER instead of crashing`() {
        val entity = dto.copy(category = "SOMETHING_NEW_FROM_THE_SERVER").toEntity(fetchedAt = 0L)
        assertThat(entity.toDomain().category).isEqualTo(VideoCategory.OTHER)
    }
}
