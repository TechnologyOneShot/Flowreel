package com.flowreel.feature.watch

import com.flowreel.core.model.MediaProviderType
import com.flowreel.core.model.PlaybackCapabilities
import com.flowreel.core.model.Video
import com.flowreel.core.model.VideoCategory
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class AutoplayNextTest {

    private fun video(id: String) = Video(
        id = id, title = "t", description = "d", thumbnailUrl = "", duration = 60.seconds,
        creatorId = "c", creatorName = "n", creatorAvatarUrl = "", viewCount = 0, likeCount = 0, publishedAt = 0,
        category = VideoCategory.OTHER, providerType = MediaProviderType.FIRST_PARTY, progress = null,
        isSaved = false, isLiked = false,
        capabilities = PlaybackCapabilities(
            streamOnly = false, backgroundPlaybackAllowed = false, pipAllowed = false, offlineAllowed = false,
            downloadToDeviceAllowed = false, captionsAvailable = false, availableQualities = emptyList(), adsEnabled = false,
        ),
    )

    private val related = listOf(video("b"), video("c"))

    @Test
    fun `advances to the first related video when this screen's video ended`() {
        assertThat(autoplayNextId(true, endedMediaId = "a", thisVideoId = "a", related = related)).isEqualTo("b")
    }

    @Test
    fun `does nothing when autoplay next is off`() {
        assertThat(autoplayNextId(false, endedMediaId = "a", thisVideoId = "a", related = related)).isNull()
    }

    @Test
    fun `a screen further back in the stack ignores a different video ending`() {
        assertThat(autoplayNextId(true, endedMediaId = "z", thisVideoId = "a", related = related)).isNull()
    }

    @Test
    fun `does nothing when there is nothing related`() {
        assertThat(autoplayNextId(true, endedMediaId = "a", thisVideoId = "a", related = emptyList())).isNull()
    }

    @Test
    fun `never loops back to the video that just ended`() {
        assertThat(autoplayNextId(true, endedMediaId = "a", thisVideoId = "a", related = listOf(video("a"), video("c")))).isEqualTo("c")
    }
}
