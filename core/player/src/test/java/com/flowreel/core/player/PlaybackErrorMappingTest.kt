package com.flowreel.core.player

import androidx.media3.common.PlaybackException
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** What the user is told when a video fails — and, in particular, that a network failure is not blamed on the video. */
class PlaybackErrorMappingTest {

    @Test
    fun `a network failure tells the user to check their connection, and can be retried`() {
        for (code in listOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        )) {
            val error = playbackErrorFor(code)
            assertThat(error.message).contains("internet connection")
            assertThat(error.isRecoverable).isTrue()
        }
    }

    @Test
    fun `a missing file or a bad HTTP status says the video is unavailable, and can be retried`() {
        for (code in listOf(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)) {
            val error = playbackErrorFor(code)
            assertThat(error.message).contains("isn't available")
            assertThat(error.isRecoverable).isTrue()
        }
    }

    @Test
    fun `an unsupported DRM scheme cannot be fixed by retrying`() {
        val error = playbackErrorFor(PlaybackException.ERROR_CODE_DRM_UNSUPPORTED_SCHEME)

        assertThat(error.isRecoverable).isFalse()
    }

    @Test
    fun `anything else gets the generic message and may be retried`() {
        val error = playbackErrorFor(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)

        assertThat(error.message).isEqualTo("This video can't be played right now.")
        assertThat(error.isRecoverable).isTrue()
    }

    @Test
    fun `every message is a real sentence for the user, never an error code`() {
        val codes = listOf(
            PlaybackException.ERROR_CODE_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_DRM_UNSUPPORTED_SCHEME,
        )
        for (code in codes) {
            assertThat(playbackErrorFor(code).message).matches(".*[a-z]{3,}.*\\.")
        }
    }
}
