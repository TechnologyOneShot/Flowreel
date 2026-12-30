package com.flowreel.core.download

/**
 * Section 14 — "Never blindly use raw server filenames." Builds a safe,
 * predictable filename from the video's own title/creator rather than
 * trusting any server-supplied name, and strips anything that could enable
 * path traversal (`/`, `\`, `..`) or break on a FAT32/exFAT-formatted SD card
 * (reserved characters, trailing dots/spaces). Public (not `internal`)
 * because DownloadRepositoryImpl in :core:data derives the same name when it
 * needs to find a file again for cancel/delete/resume.
 */
object FilenameSanitizer {

    /** e.g. `buildSafeFileName("Kurzgesagt", "Why Gravity Is Not a Force", "mp4")` → `"Kurzgesagt - Why Gravity Is Not a Force.mp4"` */
    fun buildSafeFileName(creatorName: String, title: String, extension: String): String {
        val base = "${sanitizeSegment(creatorName)} - ${sanitizeSegment(title)}".take(MAX_BASE_LENGTH)
        val safeExtension = extension.trim().trimStart('.').ifBlank { "mp4" }.filter { it.isLetterOrDigit() }
        return "$base.$safeExtension"
    }

    private fun sanitizeSegment(raw: String): String {
        val withoutTraversal = raw.replace("..", "").replace("/", "").replace("\\", "")
        val withoutReservedChars = withoutTraversal.filterNot { it in RESERVED_CHARACTERS }
        val collapsedWhitespace = withoutReservedChars.trim().replace(Regex("\\s+"), " ")
        return collapsedWhitespace.trim('.', ' ').ifBlank { "video" }
    }

    // FAT32/exFAT/NTFS reserved characters.
    private val RESERVED_CHARACTERS = charArrayOf('<', '>', ':', '"', '|', '?', '*', '\u0000')
    private const val MAX_BASE_LENGTH = 120
}
