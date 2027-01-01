package com.flowreel.core.player

/** One row of the quality menu. [maxHeight] is the cap to apply to the video, or null for Auto (the player chooses). */
data class QualityOption(val maxHeight: Int?, val label: String)

/**
 * The quality menu is built from what the stream REALLY offers (the video heights the player reports), not from a fixed list, so it
 * never shows a choice that does nothing. A single-quality file (a plain mp4) offers no choice, and no menu is shown.
 */
object QualityMenu {
    const val AUTO_LABEL = "Auto"
    private const val MIN_HEIGHT = 144

    fun label(height: Int?): String = if (height == null) AUTO_LABEL else "${height}p"

    /** Auto, then every distinct height the stream offers, tallest first. Fewer than two heights means there is nothing to choose. */
    fun options(heights: Collection<Int>): List<QualityOption> {
        val usable = heights.filter { it >= MIN_HEIGHT }.distinct().sortedDescending()
        if (usable.size < 2) return emptyList()
        return listOf(QualityOption(null, AUTO_LABEL)) + usable.map { QualityOption(it, label(it)) }
    }

    /**
     * Which row is ticked for the player's current cap: Auto when there is no cap; the cap itself if it is on the menu; otherwise the
     * tallest option that still fits under the cap (or the lowest one if the cap is below all of them).
     */
    fun selectedHeight(options: List<QualityOption>, maxHeight: Int?): Int? {
        if (maxHeight == null) return null
        val heights = options.mapNotNull { it.maxHeight }
        return heights.filter { it <= maxHeight }.maxOrNull() ?: heights.minOrNull()
    }
}
