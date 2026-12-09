package com.mardous.booming.data.local.audioprofile

import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Zero-allocation PCM decoder reading little-endian Android AudioFormat encodings directly from a
 * [ByteBuffer] without per-frame heap allocations or mutating buffer cursor state.
 */
object PcmSampleDecoder {

    // Plain integer constants matching android.media.AudioFormat.ENCODING_PCM_* for pure-JVM testability.
    const val ENCODING_PCM_16BIT = 2
    const val ENCODING_PCM_FLOAT = 4
    const val ENCODING_PCM_24BIT_PACKED = 21
    const val ENCODING_PCM_32BIT = 22

    private const val SCALE_16BIT = 1.0 / 32768.0
    private const val SCALE_24BIT = 1.0 / 8388608.0
    private const val SCALE_32BIT = 1.0 / 2147483648.0
    private const val CONTIGUOUS_GAP_TOLERANCE_US = 50_000L

    fun bytesPerSample(pcmEncoding: Int): Int = when (pcmEncoding) {
        ENCODING_PCM_16BIT -> 2
        ENCODING_PCM_24BIT_PACKED -> 3
        ENCODING_PCM_32BIT, ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    /**
     * Accumulates normalized L/R energy, stereo difference, and first-order high-frequency energy
     * directly into [accumulator] with zero per-frame allocations.
     */
    fun decodeInto(
        timestampUs: Long,
        sampleRate: Int,
        channels: Int,
        pcmEncoding: Int,
        buffer: ByteBuffer,
        accumulator: BucketAccumulator
    ) {
        val sampleBytes = bytesPerSample(pcmEncoding)
        if (sampleBytes == 0 || sampleRate <= 0 || channels <= 0) return

        val startPos = buffer.position()
        val limit = buffer.limit()
        val remainingBytes = limit - startPos
        val frameBytes = sampleBytes * channels
        if (remainingBytes < frameBytes) return

        val frameCount = remainingBytes / frameBytes
        val bucketUs = accumulator.bucketDurationMs * 1_000L
        val chunkStartUs = timestampUs.coerceAtLeast(0L)
        val isContiguous = accumulator.hasPreviousSample &&
            abs(chunkStartUs - accumulator.expectedNextTimestampUs) <= CONTIGUOUS_GAP_TOLERANCE_US

        var hasPrev = isContiguous
        var prevL = accumulator.previousLeft
        var prevR = accumulator.previousRight
        var lastL = 0.0
        var lastR = 0.0
        var offset = startPos

        for (frame in 0 until frameCount) {
            val left = readNormalizedSample(buffer, offset, pcmEncoding)
            val right = if (channels >= 2) {
                readNormalizedSample(buffer, offset + sampleBytes, pcmEncoding)
            } else {
                left
            }
            offset += frameBytes

            val frameTimeUs = chunkStartUs + (frame.toLong() * 1_000_000L) / sampleRate.toLong()
            val bucketIndex = (frameTimeUs / bucketUs).toInt()
                .coerceIn(0, accumulator.bucketCount - 1)

            val diffL = if (hasPrev) left - prevL else 0.0
            val diffR = if (hasPrev) right - prevR else 0.0
            val hfEnergy = if (hasPrev) 0.5 * (diffL * diffL + diffR * diffR) else 0.0

            accumulator.addSample(
                bucketIndex = bucketIndex,
                left = left,
                right = right,
                hfEnergySq = hfEnergy,
                hasHf = hasPrev,
                isStereo = channels >= 2
            )

            prevL = left
            prevR = right
            lastL = left
            lastR = right
            hasPrev = true
        }

        accumulator.previousLeft = lastL
        accumulator.previousRight = lastR
        accumulator.hasPreviousSample = true
        accumulator.expectedNextTimestampUs =
            chunkStartUs + (frameCount.toLong() * 1_000_000L) / sampleRate.toLong()
    }

    private fun readNormalizedSample(
        buffer: ByteBuffer,
        offset: Int,
        pcmEncoding: Int
    ): Double = when (pcmEncoding) {
        ENCODING_PCM_16BIT -> {
            val raw = (buffer.get(offset + 1).toInt() shl 8) or
                (buffer.get(offset).toInt() and 0xFF)
            raw.toDouble() * SCALE_16BIT
        }
        ENCODING_PCM_24BIT_PACKED -> {
            val raw = ((buffer.get(offset + 2).toInt() shl 24) or
                ((buffer.get(offset + 1).toInt() and 0xFF) shl 16) or
                ((buffer.get(offset).toInt() and 0xFF) shl 8)) shr 8
            raw.toDouble() * SCALE_24BIT
        }
        ENCODING_PCM_32BIT -> {
            val raw = (buffer.get(offset + 3).toInt() shl 24) or
                ((buffer.get(offset + 2).toInt() and 0xFF) shl 16) or
                ((buffer.get(offset + 1).toInt() and 0xFF) shl 8) or
                (buffer.get(offset).toInt() and 0xFF)
            raw.toDouble() * SCALE_32BIT
        }
        ENCODING_PCM_FLOAT -> {
            val bits = (buffer.get(offset + 3).toInt() shl 24) or
                ((buffer.get(offset + 2).toInt() and 0xFF) shl 16) or
                ((buffer.get(offset + 1).toInt() and 0xFF) shl 8) or
                (buffer.get(offset).toInt() and 0xFF)
            val sample = Float.fromBits(bits).toDouble()
            if (sample.isFinite()) sample.coerceIn(-1.0, 1.0) else 0.0
        }
        else -> 0.0
    }
}
