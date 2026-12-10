package com.mardous.booming.core.model.audioprofile

import kotlin.math.ceil
import kotlin.math.floor

data class EnergyProfile(
    val durationMs: Long,
    val bucketDurationMs: Long,
    val rmsBuckets: FloatArray,
    val isRefined: Boolean
) {
    fun sampleBars(startMs: Long, endMs: Long, barCount: Int): FloatArray {
        if (barCount <= 0) return FloatArray(0)
        if (rmsBuckets.isEmpty() || durationMs <= 0L || bucketDurationMs <= 0L) {
            return FloatArray(barCount)
        }

        val clampedStart = startMs.coerceIn(0L, durationMs)
        val clampedEnd = endMs.coerceIn(clampedStart, durationMs)
        val spanMs = clampedEnd - clampedStart
        if (spanMs <= 0L) {
            return FloatArray(barCount)
        }

        val bucketMs = bucketDurationMs.toDouble()
        val spanDouble = spanMs.toDouble()
        val barCountDouble = barCount.toDouble()
        val lastBucket = rmsBuckets.lastIndex

        return FloatArray(barCount) { barIndex ->
            val barStartMs = clampedStart.toDouble() + (barIndex.toDouble() * spanDouble) / barCountDouble
            val barEndMs = clampedStart.toDouble() + ((barIndex + 1).toDouble() * spanDouble) / barCountDouble
            val startBucket = floor(barStartMs / bucketMs + 1e-9).toInt().coerceIn(0, lastBucket)
            val endBucket = (ceil(barEndMs / bucketMs - 1e-9).toInt() - 1).coerceIn(startBucket, lastBucket)

            var maxEnergy = 0f
            for (bucketIndex in startBucket..endBucket) {
                val sample = rmsBuckets[bucketIndex]
                if (sample.isFinite() && sample > maxEnergy) {
                    maxEnergy = sample
                }
            }
            maxEnergy
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EnergyProfile) return false
        return durationMs == other.durationMs &&
            bucketDurationMs == other.bucketDurationMs &&
            isRefined == other.isRefined &&
            rmsBuckets.contentEquals(other.rmsBuckets)
    }

    override fun hashCode(): Int {
        var result = durationMs.hashCode()
        result = 31 * result + bucketDurationMs.hashCode()
        result = 31 * result + rmsBuckets.contentHashCode()
        result = 31 * result + isRefined.hashCode()
        return result
    }
}
