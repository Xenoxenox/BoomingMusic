package com.mardous.booming.core.model.audioprofile

data class HighlightSegment(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val peakScore: Float,
    val averageScore: Float
) {
    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(0L)

    fun contains(positionMs: Long): Boolean = positionMs in startMs..endMs
}
