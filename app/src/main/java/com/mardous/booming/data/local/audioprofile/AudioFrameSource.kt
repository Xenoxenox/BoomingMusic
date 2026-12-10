package com.mardous.booming.data.local.audioprofile

import com.mardous.booming.core.model.audioprofile.HighlightDetectionMode
import com.mardous.booming.data.model.Song
import java.nio.ByteBuffer

/**
 * Immutable input descriptor for analyzing a single audio track.
 * Uses plain primitives/strings so pure-JVM unit tests require no Android Uri runtime.
 */
data class AudioAnalysisRequest(
    val songId: Long,
    val sourceKey: String,
    val uriString: String,
    val filePath: String,
    val durationMs: Long,
    val fileSize: Long,
    val lastModified: Long,
    val detectionMode: HighlightDetectionMode = HighlightDetectionMode.AsmrBinaural
) {
    companion object {
        fun fromSong(
            song: Song,
            detectionMode: HighlightDetectionMode = HighlightDetectionMode.AsmrBinaural
        ): AudioAnalysisRequest {
            val uriString = runCatching { song.uri.toString() }.getOrDefault("")
            val sourceKey = uriString.ifBlank { song.data }
            return AudioAnalysisRequest(
                songId = song.id,
                sourceKey = sourceKey,
                uriString = uriString,
                filePath = song.data,
                durationMs = song.duration,
                fileSize = song.size,
                lastModified = song.rawDateModified,
                detectionMode = detectionMode
            )
        }
    }
}

/**
 * Zero-allocation callback receiving decoded little-endian PCM frames.
 */
fun interface PcmChunkConsumer {
    fun onChunk(
        timestampUs: Long,
        sampleRate: Int,
        channels: Int,
        pcmEncoding: Int,
        buffer: ByteBuffer
    )
}

data class CoarseDecodeResult(
    val durationMs: Long,
    val seekable: Boolean,
    val isSeekableFast: Boolean = false
)

data class RefinedDecodeResult(
    val durationMs: Long,
    val completed: Boolean
)

/**
 * Seam abstracting decoded PCM frame delivery for Stage 1 coarse seek-sampling and Stage 2 refinement.
 */
interface AudioFrameSource {
    suspend fun probeDurationMs(request: AudioAnalysisRequest): Long = request.durationMs

    suspend fun decodeCoarse(
        request: AudioAnalysisRequest,
        anchorCount: Int,
        onChunk: PcmChunkConsumer
    ): CoarseDecodeResult

    suspend fun decodeRefined(
        request: AudioAnalysisRequest,
        isSeekableFast: Boolean,
        bucketDurationMs: Long,
        onChunk: PcmChunkConsumer,
        onProgressFraction: (Float) -> Unit
    ): RefinedDecodeResult
}
