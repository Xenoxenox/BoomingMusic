package com.mardous.booming.data.local.audioprofile

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import kotlin.math.ceil
import kotlin.math.max

/**
 * Android [MediaExtractor] + [MediaCodec] implementation of [AudioFrameSource].
 *
 * Supports two-stage seek-sampled decoding on fast-seekable containers and automatic
 * sequential streaming fallback when seeking is unsupported or non-monotonic.
 */
class MediaCodecAudioFrameSource(
    private val context: Context
) : AudioFrameSource {

    override suspend fun probeDurationMs(request: AudioAnalysisRequest): Long {
        if (request.durationMs > 0L) return request.durationMs
        var pfd: ParcelFileDescriptor? = null
        var extractor: MediaExtractor? = null
        return try {
            pfd = openFileDescriptor(request) ?: return 0L
            extractor = MediaExtractor().apply {
                setDataSource(pfd.fileDescriptor)
            }
            val trackIndex = selectFirstAudioTrack(extractor)
            if (trackIndex < 0) return 0L
            val inputFormat = extractor.getTrackFormat(trackIndex)
            if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                (inputFormat.getLong(MediaFormat.KEY_DURATION) / 1_000L).coerceAtLeast(0L)
            } else {
                0L
            }
        } catch (_: Exception) {
            0L
        } finally {
            closeQuietly { extractor?.release() }
            closeQuietly { pfd?.close() }
        }
    }

    override suspend fun decodeCoarse(
        request: AudioAnalysisRequest,
        anchorCount: Int,
        onChunk: PcmChunkConsumer
    ): CoarseDecodeResult {
        return withAudioDecoder(request) { session ->
            val durationUs = session.durationMs * 1_000L
            if (durationUs <= 0L) {
                return@withAudioDecoder CoarseDecodeResult(
                    durationMs = session.durationMs,
                    seekable = false
                )
            }

            val safeAnchors = anchorCount.coerceAtLeast(1)
            val stepUs = durationUs.toDouble() / safeAnchors.toDouble()
            val maxStartUs = (durationUs - COARSE_ANCHOR_WINDOW_US).coerceAtLeast(0L)

            var prevSampleTimeUs = Long.MIN_VALUE
            var prevTargetUs = Long.MIN_VALUE
            var stalledSeekCount = 0
            var totalSeekNs = 0L
            var seekCount = 0

            for (i in 0 until safeAnchors) {
                currentCoroutineContext().ensureActive()

                val targetUs = if (i == 0) {
                    0L
                } else {
                    (i.toDouble() * stepUs).toLong().coerceIn(0L, maxStartUs)
                }

                val seekStartNs = System.nanoTime()
                session.extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                totalSeekNs += System.nanoTime() - seekStartNs
                seekCount++

                val actualUs = session.extractor.sampleTime
                if (actualUs < 0L) {
                    return@withAudioDecoder CoarseDecodeResult(
                        durationMs = session.durationMs,
                        seekable = false
                    )
                }

                if (i > 0) {
                    if (actualUs < prevSampleTimeUs) {
                        return@withAudioDecoder CoarseDecodeResult(
                            durationMs = session.durationMs,
                            seekable = false
                        )
                    }
                    if (actualUs == prevSampleTimeUs) {
                        stalledSeekCount++
                        val snappedFar = (targetUs - prevTargetUs) > SNAP_BACK_TOLERANCE_US
                        if (stalledSeekCount >= MAX_STALLED_SEEKS || snappedFar) {
                            return@withAudioDecoder CoarseDecodeResult(
                                durationMs = session.durationMs,
                                seekable = false
                            )
                        }
                    } else {
                        stalledSeekCount = 0
                    }
                }

                prevSampleTimeUs = actualUs
                prevTargetUs = targetUs

                if (i > 0) {
                    session.codec.flush()
                }
                pumpDecoder(
                    session = session,
                    windowUs = COARSE_ANCHOR_WINDOW_US,
                    durationUs = durationUs,
                    onChunk = onChunk,
                    onProgressFraction = null
                )
            }

            val avgSeekMs = totalSeekNs.toDouble() / (seekCount.coerceAtLeast(1) * 1_000_000.0)
            CoarseDecodeResult(
                durationMs = session.durationMs,
                seekable = true,
                isSeekableFast = avgSeekMs < FAST_SEEK_AVG_MS
            )
        } ?: CoarseDecodeResult(durationMs = request.durationMs, seekable = false)
    }

    override suspend fun decodeRefined(
        request: AudioAnalysisRequest,
        isSeekableFast: Boolean,
        bucketDurationMs: Long,
        onChunk: PcmChunkConsumer,
        onProgressFraction: (Float) -> Unit
    ): RefinedDecodeResult {
        var resolvedDurationMs = request.durationMs
        val completed = withAudioDecoder(request) { session ->
            resolvedDurationMs = session.durationMs
            val durationMs = session.durationMs
            val durationUs = durationMs * 1_000L
            if (durationUs <= 0L) {
                return@withAudioDecoder false
            }

            if (isSeekableFast && durationMs > AcousticFeatureExtractor.TWO_HOURS_MS) {
                val safeBucketMs = bucketDurationMs.coerceAtLeast(1_000L)
                val bucketCount = ceil(durationMs.toDouble() / safeBucketMs.toDouble())
                    .toInt()
                    .coerceAtLeast(1)

                for (bucketIndex in 0 until bucketCount) {
                    currentCoroutineContext().ensureActive()

                    val targetUs = bucketIndex.toLong() * safeBucketMs * 1_000L
                    session.extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    if (session.extractor.sampleTime < 0L) {
                        continue
                    }
                    if (bucketIndex > 0) {
                        session.codec.flush()
                    }
                    pumpDecoder(
                        session = session,
                        windowUs = REFINED_STRIDED_WINDOW_US,
                        durationUs = durationUs,
                        onChunk = onChunk,
                        onProgressFraction = null
                    )

                    if (bucketIndex % PROGRESS_STRIDE_INTERVAL == 0 || bucketIndex == bucketCount - 1) {
                        onProgressFraction(((bucketIndex + 1).toFloat() / bucketCount.toFloat()).coerceIn(0f, 1f))
                    }
                }
                true
            } else {
                pumpDecoder(
                    session = session,
                    windowUs = null,
                    durationUs = durationUs,
                    onChunk = onChunk,
                    onProgressFraction = onProgressFraction
                )
                onProgressFraction(1f)
                true
            }
        } ?: false

        return RefinedDecodeResult(
            durationMs = resolvedDurationMs,
            completed = completed
        )
    }

    private suspend fun pumpDecoder(
        session: DecoderSession,
        windowUs: Long?,
        durationUs: Long,
        onChunk: PcmChunkConsumer,
        onProgressFraction: ((Float) -> Unit)?
    ) {
        val codec = session.codec
        val extractor = session.extractor
        val bufferInfo = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        var firstPtsUs = Long.MIN_VALUE
        var lastReportedProgress = 0f
        var idleIterations = 0

        while (!outputDone) {
            currentCoroutineContext().ensureActive()

            if (!inputDone) {
                val inputIndex = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                if (inputIndex >= 0) {
                    val inputBuffer = codec.getInputBuffer(inputIndex)
                    if (inputBuffer != null) {
                        val sampleSize = extractor.readSampleData(inputBuffer, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                            codec.queueInputBuffer(inputIndex, 0, sampleSize, ptsUs, 0)
                            extractor.advance()
                        }
                    }
                }
            }

            val outIndex = codec.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
            when {
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    session.updateFormat(codec.outputFormat)
                    idleIterations = 0
                }
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    idleIterations++
                    if (idleIterations > MAX_IDLE_ITERATIONS && inputDone) {
                        outputDone = true
                    }
                }
                outIndex >= 0 -> {
                    idleIterations = 0
                    try {
                        if (bufferInfo.size > 0) {
                            val outBuffer = codec.getOutputBuffer(outIndex)
                            if (outBuffer != null) {
                                outBuffer.position(bufferInfo.offset)
                                outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                                val ptsUs = bufferInfo.presentationTimeUs.coerceAtLeast(0L)
                                if (firstPtsUs == Long.MIN_VALUE) {
                                    firstPtsUs = ptsUs
                                }
                                onChunk.onChunk(
                                    timestampUs = ptsUs,
                                    sampleRate = session.sampleRate,
                                    channels = session.channels,
                                    pcmEncoding = session.pcmEncoding,
                                    buffer = outBuffer
                                )
                                if (windowUs != null && ptsUs - firstPtsUs >= windowUs) {
                                    outputDone = true
                                } else if (onProgressFraction != null && durationUs > 0L) {
                                    val fraction = (ptsUs.toDouble() / durationUs.toDouble())
                                        .toFloat()
                                        .coerceIn(0f, 1f)
                                    if (fraction - lastReportedProgress >= STREAMING_PROGRESS_INTERVAL) {
                                        lastReportedProgress = fraction
                                        onProgressFraction(fraction)
                                    }
                                }
                            }
                        }
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    } finally {
                        codec.releaseOutputBuffer(outIndex, false)
                    }
                }
            }
        }
    }

    private inline fun <T> withAudioDecoder(
        request: AudioAnalysisRequest,
        block: (DecoderSession) -> T
    ): T? {
        var pfd: ParcelFileDescriptor? = null
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        try {
            pfd = openFileDescriptor(request) ?: return null
            extractor = MediaExtractor().apply {
                setDataSource(pfd.fileDescriptor)
            }
            val trackIndex = selectFirstAudioTrack(extractor)
            if (trackIndex < 0) return null

            extractor.selectTrack(trackIndex)
            val inputFormat = extractor.getTrackFormat(trackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return null

            val formatDurationMs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                (inputFormat.getLong(MediaFormat.KEY_DURATION) / 1_000L).coerceAtLeast(0L)
            } else {
                0L
            }
            val durationMs = max(request.durationMs, formatDurationMs)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                inputFormat.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            }

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(inputFormat, null, null, 0)
                start()
            }

            val initialSampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                DEFAULT_SAMPLE_RATE
            }
            val initialChannels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                DEFAULT_CHANNELS
            }
            val initialPcmEncoding = readPcmEncoding(codec.outputFormat)

            val session = DecoderSession(
                extractor = extractor,
                codec = codec,
                durationMs = durationMs,
                sampleRate = initialSampleRate,
                channels = initialChannels,
                pcmEncoding = initialPcmEncoding
            )
            return block(session)
        } finally {
            closeQuietly { codec?.stop() }
            closeQuietly { codec?.release() }
            closeQuietly { extractor?.release() }
            closeQuietly { pfd?.close() }
        }
    }

    private inline fun closeQuietly(action: () -> Unit) {
        try {
            action()
        } catch (_: Throwable) {
            // Best-effort cleanup in finally block.
        }
    }

    private fun openFileDescriptor(request: AudioAnalysisRequest): ParcelFileDescriptor? {
        if (request.uriString.isNotBlank()) {
            val fromUri = runCatching {
                context.contentResolver.openFileDescriptor(Uri.parse(request.uriString), "r")
            }.getOrNull()
            if (fromUri != null) return fromUri
        }
        if (request.filePath.isNotBlank()) {
            val file = File(request.filePath)
            if (file.isFile) {
                return runCatching {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                }.getOrNull()
            }
        }
        return null
    }

    private fun selectFirstAudioTrack(extractor: MediaExtractor): Int {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME)
            if (mime != null && mime.startsWith("audio/")) {
                return i
            }
        }
        return -1
    }

    private fun readPcmEncoding(format: MediaFormat): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            format.containsKey(MediaFormat.KEY_PCM_ENCODING)
        ) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else {
            AudioFormat.ENCODING_PCM_16BIT
        }
    }

    private class DecoderSession(
        val extractor: MediaExtractor,
        val codec: MediaCodec,
        val durationMs: Long,
        var sampleRate: Int,
        var channels: Int,
        var pcmEncoding: Int
    ) {
        fun updateFormat(outputFormat: MediaFormat) {
            if (outputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                sampleRate = outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            }
            if (outputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                channels = outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)
            ) {
                pcmEncoding = outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
            }
        }
    }

    companion object {
        private const val CODEC_TIMEOUT_US = 10_000L
        private const val COARSE_ANCHOR_WINDOW_US = 200_000L
        private const val REFINED_STRIDED_WINDOW_US = 250_000L
        private const val FAST_SEEK_AVG_MS = 15.0
        private const val SNAP_BACK_TOLERANCE_US = 10_000_000L
        private const val MAX_STALLED_SEEKS = 2
        private const val PROGRESS_STRIDE_INTERVAL = 16
        private const val STREAMING_PROGRESS_INTERVAL = 0.02f
        private const val MAX_IDLE_ITERATIONS = 50
        private const val DEFAULT_SAMPLE_RATE = 48_000
        private const val DEFAULT_CHANNELS = 2
    }
}
