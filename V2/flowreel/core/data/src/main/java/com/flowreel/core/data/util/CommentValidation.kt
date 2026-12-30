package com.flowreel.core.data.util

/** Section 39 — client-side input validation. The server must enforce the same limit; this just stops the obvious cases early. */
const val MAX_COMMENT_LENGTH = 500

/** The comment to send, or `null` if it's blank or too long. */
fun normalizeComment(raw: String): String? {
    val trimmed = raw.trim()
    return trimmed.takeIf { it.isNotEmpty() && it.length <= MAX_COMMENT_LENGTH }
}
