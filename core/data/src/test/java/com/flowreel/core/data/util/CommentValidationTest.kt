package com.flowreel.core.data.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CommentValidationTest {

    @Test
    fun `surrounding whitespace is trimmed`() {
        assertThat(normalizeComment("  great video \n")).isEqualTo("great video")
    }

    @Test
    fun `blank input is rejected`() {
        assertThat(normalizeComment("")).isNull()
        assertThat(normalizeComment("   \n\t ")).isNull()
    }

    @Test
    fun `the length limit is inclusive`() {
        assertThat(normalizeComment("x".repeat(MAX_COMMENT_LENGTH))).isNotNull()
        assertThat(normalizeComment("x".repeat(MAX_COMMENT_LENGTH + 1))).isNull()
    }

    @Test
    fun `the limit counts what will be sent, not what was typed`() {
        // Padding that trim() removes must not push a valid comment over the limit.
        assertThat(normalizeComment("  " + "x".repeat(MAX_COMMENT_LENGTH) + "  ")).isNotNull()
    }
}
