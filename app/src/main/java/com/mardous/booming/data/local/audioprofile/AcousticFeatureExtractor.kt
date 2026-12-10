package com.mardous.booming.data.local.audioprofile

import com.mardous.booming.core.model.audioprofile.EnergyProfile
import com.mardous.booming.core.model.audioprofile.HighlightDetectionMode
import com.mardous.booming.core.model.audioprofile.HighlightSegment
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pre-allocated primitive accumulator collecting per-bucket acoustic sums from decoded PCM frames.
 */
class BucketAccumulator(
    val durationMs: Long,
    val bucketDurationMs: Long
) {
    val bucketCount: Int = ceil(durationMs.toDouble() / bucketDurationMs.toDouble())
        .toInt()
        .coerceAtLeast(1)

    private val sumEnergySq = DoubleArray(bucketCount)
    private val sumSideSq = DoubleArray(bucketCount)
    private val sumMidSq = DoubleArray(bucketCount)
    private val sumHfSq = DoubleArray(bucketCount)
    private val sampleCounts = IntArray(bucketCount)
    private val hfCounts = IntArray(bucketCount)
    private val stereoCounts = IntArray(bucketCount)

    var totalSamples: Long = 0L
        private set

    var hasPreviousSample: Boolean = false
    var previousLeft: Double = 0.0
    var previousRight: Double = 0.0
    var expectedNextTimestampUs: Long = 0L

    fun consumeChunk(
        timestampUs: Long,
        sampleRate: Int,
        channels: Int,
        pcmEncoding: Int,
        buffer: ByteBuffer
    ) {
        PcmSampleDecoder.decodeInto(
            timestampUs = timestampUs,
            sampleRate = sampleRate,
            channels = channels,
            pcmEncoding = pcmEncoding,
            buffer = buffer,
            accumulator = this
        )
    }

    fun addSample(
        bucketIndex: Int,
        left: Double,
        right: Double,
        hfEnergySq: Double,
        hasHf: Boolean,
        isStereo: Boolean
    ) {
        sumEnergySq[bucketIndex] += 0.5 * (left * left + right * right)
        if (isStereo) {
            val side = left - right
            val mid = left + right
            sumSideSq[bucketIndex] += side * side
            sumMidSq[bucketIndex] += mid * mid
            stereoCounts[bucketIndex]++
        }
        if (hasHf) {
            sumHfSq[bucketIndex] += hfEnergySq
            hfCounts[bucketIndex]++
        }
        sampleCounts[bucketIndex]++
        totalSamples++
    }

    fun buildResult(
        detectionMode: HighlightDetectionMode,
        isRefined: Boolean,
        interpolateUnobserved: Boolean = !isRefined
    ): ExtractedAudioProfile {
        val rawRms = FloatArray(bucketCount)
        val rawBinaural = FloatArray(bucketCount)
        val rawHf = FloatArray(bucketCount)
        val observed = BooleanArray(bucketCount)
        var stereoSamples = 0L

        for (i in 0 until bucketCount) {
            val count = sampleCounts[i]
            if (count > 0) {
                observed[i] = true
                rawRms[i] = sqrt(sumEnergySq[i] / count.toDouble()).toFloat()
                val hfCount = hfCounts[i]
                if (hfCount > 0) {
                    rawHf[i] = sqrt(sumHfSq[i] / hfCount.toDouble()).toFloat()
                }
                val sCount = stereoCounts[i]
                if (sCount > 0) {
                    stereoSamples += sCount
                    val meanSideSq = sumSideSq[i] / sCount.toDouble()
                    val meanMidSq = sumMidSq[i] / sCount.toDouble()
                    val binauralDiff = sqrt(meanSideSq)
                    val sideRatio = meanSideSq / (meanSideSq + meanMidSq + 1e-9)
                    rawBinaural[i] = (binauralDiff * sideRatio).toFloat()
                }
            }
        }

        if (interpolateUnobserved) {
            interpolateUnobservedBuckets(rawRms, observed)
            interpolateUnobservedBuckets(rawBinaural, observed)
            interpolateUnobservedBuckets(rawHf, observed)
        }

        return AcousticFeatureExtractor.extractProfileAndHighlights(
            durationMs = durationMs,
            bucketDurationMs = bucketDurationMs,
            rawRms = rawRms,
            rawBinaural = rawBinaural,
            rawHf = rawHf,
            hasStereoChannels = stereoSamples > 0L,
            detectionMode = detectionMode,
            isRefined = isRefined
        )
    }

    private fun interpolateUnobservedBuckets(values: FloatArray, observed: BooleanArray) {
        var prevIndex = -1
        for (i in values.indices) {
            if (observed[i]) {
                if (prevIndex == -1) {
                    for (j in 0 until i) {
                        values[j] = values[i]
                    }
                } else if (i - prevIndex > 1) {
                    val startVal = values[prevIndex]
                    val endVal = values[i]
                    val span = (i - prevIndex).toFloat()
                    for (j in (prevIndex + 1) until i) {
                        val t = (j - prevIndex).toFloat() / span
                        values[j] = startVal + (endVal - startVal) * t
                    }
                }
                prevIndex = i
            }
        }
        if (prevIndex in 0 until values.lastIndex) {
            val tailValue = values[prevIndex]
            for (j in (prevIndex + 1) until values.size) {
                values[j] = tailValue
            }
        }
    }
}

data class ExtractedAudioProfile(
    val profile: EnergyProfile,
    val highlights: List<HighlightSegment>
)

object AcousticFeatureExtractor {

    const val TWO_HOURS_MS = 2L * 3_600_000L
    const val BUCKET_DURATION_STANDARD_MS = 1_000L
    const val BUCKET_DURATION_LONG_MS = 2_000L

    private const val PERCEPTUAL_EXPONENT = 0.45f
    private const val NOISE_FLOOR_RMS = 1e-4f
    private const val MIN_RMS_CEIL = 0.05f
    private const val MIN_BINAURAL_CEIL = 0.015f
    private const val MIN_HF_CEIL = 0.02f
    private const val STEREO_ACTIVITY_FLOOR = 0.01f

    private const val SMOOTHING_WINDOW_MS = 10_000L
    private const val THRESHOLD_K = 1.5f
    private const val MIN_FLAT_CONTRAST = 0.10f
    private const val MIN_PROMINENCE = 0.12f
    private const val CONTRAST_CAP_RATIO = 0.50f
    private const val MICRO_SPIKE_MAX_MS = 5_000L
    private const val MERGE_GAP_MAX_MS = 25_000L
    private const val MIN_HIGHLIGHT_DURATION_MS = 30_000L

    fun bucketDurationFor(durationMs: Long): Long =
        if (durationMs > TWO_HOURS_MS) BUCKET_DURATION_LONG_MS else BUCKET_DURATION_STANDARD_MS

    fun extractProfileAndHighlights(
        durationMs: Long,
        bucketDurationMs: Long,
        rawRms: FloatArray,
        rawBinaural: FloatArray,
        rawHf: FloatArray,
        hasStereoChannels: Boolean,
        detectionMode: HighlightDetectionMode,
        isRefined: Boolean
    ): ExtractedAudioProfile {
        val rmsBuckets = normalizePerceptual(rawRms, MIN_RMS_CEIL)
        val profile = EnergyProfile(
            durationMs = durationMs,
            bucketDurationMs = bucketDurationMs,
            rmsBuckets = rmsBuckets,
            isRefined = isRefined
        )

        val normBinaural = normalizePerceptual(rawBinaural, MIN_BINAURAL_CEIL)
        val normHf = normalizePerceptual(rawHf, MIN_HF_CEIL)
        val binauralP99 = percentile(rawBinaural, 0.99f)
        val hasStereoEnergy = hasStereoChannels && binauralP99 > STEREO_ACTIVITY_FLOOR

        val rawScores = FloatArray(rmsBuckets.size) { i ->
            when (detectionMode) {
                HighlightDetectionMode.GeneralLoudness -> rmsBuckets[i]
                HighlightDetectionMode.AsmrBinaural -> {
                    if (hasStereoEnergy) {
                        val stereoGate = (0.35f + 0.65f * normBinaural[i]).coerceIn(0.35f, 1f)
                        (0.15f * rmsBuckets[i] * stereoGate +
                            0.55f * normBinaural[i] +
                            0.30f * normHf[i] * stereoGate).coerceIn(0f, 1f)
                    } else {
                        (0.45f * rmsBuckets[i] + 0.55f * normHf[i]).coerceIn(0f, 1f)
                    }
                }
            }
        }

        val highlights = detectHighlights(
            scores = rawScores,
            durationMs = durationMs,
            bucketDurationMs = bucketDurationMs
        )
        return ExtractedAudioProfile(profile = profile, highlights = highlights)
    }

    private fun normalizePerceptual(raw: FloatArray, minCeil: Float): FloatArray {
        if (raw.isEmpty()) return FloatArray(0)
        val perc = FloatArray(raw.size) { i ->
            val v = raw[i]
            if (v.isFinite() && v > NOISE_FLOOR_RMS) v.pow(PERCEPTUAL_EXPONENT) else 0f
        }
        val p99 = max(percentile(perc, 0.99f), minCeil)
        return FloatArray(perc.size) { i ->
            (perc[i] / p99).coerceIn(0f, 1f)
        }
    }

    private fun detectHighlights(
        scores: FloatArray,
        durationMs: Long,
        bucketDurationMs: Long
    ): List<HighlightSegment> {
        if (scores.isEmpty() || durationMs <= 0L || bucketDurationMs <= 0L) {
            return emptyList()
        }

        val smoothed = smoothScores(scores, bucketDurationMs)
        val sorted = smoothed.copyOf().apply { sort() }
        val median = percentileSorted(sorted, 0.50f)
        val p95 = percentileSorted(sorted, 0.95f)
        val maxSmoothed = sorted.last()
        val contrast = maxSmoothed - median
        val effectiveContrast = max(p95 - median, contrast)
        if (effectiveContrast < MIN_FLAT_CONTRAST) {
            return emptyList()
        }

        val deviations = FloatArray(smoothed.size) { i -> abs(smoothed[i] - median) }.apply { sort() }
        val mad = percentileSorted(deviations, 0.50f) * 1.4826f
        val iqr = (percentileSorted(sorted, 0.75f) - percentileSorted(sorted, 0.25f)) * 0.7413f
        val spread = if (mad > 1e-4f) mad else iqr

        val adaptiveOffset = max(THRESHOLD_K * spread, MIN_PROMINENCE)
        val cappedOffset = min(adaptiveOffset, max(MIN_PROMINENCE, CONTRAST_CAP_RATIO * contrast))
        val threshold = median + cappedOffset

        // Collect contiguous runs above threshold, dropping micro-spikes < 5s before merging.
        val candidates = mutableListOf<LongArray>()
        var runStart = -1
        for (i in smoothed.indices) {
            if (smoothed[i] >= threshold) {
                if (runStart < 0) runStart = i
            } else if (runStart >= 0) {
                addCandidateIfNotMicroSpike(candidates, runStart, i - 1, durationMs, bucketDurationMs)
                runStart = -1
            }
        }
        if (runStart >= 0) {
            addCandidateIfNotMicroSpike(candidates, runStart, smoothed.lastIndex, durationMs, bucketDurationMs)
        }
        if (candidates.isEmpty()) return emptyList()

        // Merge intervals separated by <= 25s.
        val merged = mutableListOf<LongArray>()
        var current = candidates[0]
        for (i in 1 until candidates.size) {
            val next = candidates[i]
            if (next[0] - current[1] <= MERGE_GAP_MAX_MS) {
                current[1] = max(current[1], next[1])
            } else {
                merged.add(current)
                current = next
            }
        }
        merged.add(current)

        val result = ArrayList<HighlightSegment>(merged.size)
        var segmentIndex = 1
        for (interval in merged) {
            val startMs = interval[0]
            val endMs = interval[1]
            if (endMs - startMs < MIN_HIGHLIGHT_DURATION_MS) continue

            val startBucket = (startMs / bucketDurationMs).toInt().coerceIn(0, smoothed.lastIndex)
            val endBucket = ((endMs - 1L) / bucketDurationMs).toInt().coerceIn(startBucket, smoothed.lastIndex)
            var peak = 0f
            var sum = 0f
            var count = 0
            for (b in startBucket..endBucket) {
                val s = smoothed[b]
                if (s > peak) peak = s
                sum += s
                count++
            }
            val avg = if (count > 0) sum / count.toFloat() else 0f
            result.add(
                HighlightSegment(
                    index = segmentIndex++,
                    startMs = startMs,
                    endMs = endMs,
                    peakScore = peak.coerceIn(0f, 1f),
                    averageScore = avg.coerceIn(0f, 1f)
                )
            )
        }
        return result
    }

    private fun addCandidateIfNotMicroSpike(
        out: MutableList<LongArray>,
        startBucket: Int,
        endBucket: Int,
        durationMs: Long,
        bucketDurationMs: Long
    ) {
        val startMs = startBucket.toLong() * bucketDurationMs
        val endMs = min(durationMs, (endBucket + 1L) * bucketDurationMs)
        if (endMs - startMs >= MICRO_SPIKE_MAX_MS) {
            out.add(longArrayOf(startMs, endMs))
        }
    }

    private fun smoothScores(scores: FloatArray, bucketDurationMs: Long): FloatArray {
        val windowBuckets = (SMOOTHING_WINDOW_MS.toFloat() / bucketDurationMs.toFloat())
            .roundToInt()
            .coerceAtLeast(3)
        val oddWindow = if (windowBuckets % 2 == 0) windowBuckets - 1 else windowBuckets
        val radius = (oddWindow - 1) / 2
        if (radius <= 0 || scores.size < 3) return scores.copyOf()

        // Running median eliminates <= 3s impulsive noise without smearing edges into adjacent gaps.
        val window = FloatArray(radius * 2 + 1)
        return FloatArray(scores.size) { i ->
            val from = max(0, i - radius)
            val to = min(scores.lastIndex, i + radius)
            val count = to - from + 1
            for (k in 0 until count) {
                window[k] = scores[from + k]
            }
            window.sort(0, count)
            window[count / 2]
        }
    }

    private fun percentile(values: FloatArray, fraction: Float): Float {
        if (values.isEmpty()) return 0f
        val copy = values.copyOf().apply { sort() }
        return percentileSorted(copy, fraction)
    }

    private fun percentileSorted(sorted: FloatArray, fraction: Float): Float {
        if (sorted.isEmpty()) return 0f
        val clamped = fraction.coerceIn(0f, 1f)
        val idx = (clamped * sorted.lastIndex.toFloat()).roundToInt().coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }
}
