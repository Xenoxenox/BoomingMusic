package com.mardous.booming.data.local.audioprofile

import com.mardous.booming.core.model.audioprofile.EnergyProfile
import com.mardous.booming.core.model.audioprofile.HighlightSegment
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import kotlin.math.roundToInt

data class CachedAudioProfile(
    val profile: EnergyProfile,
    val highlights: List<HighlightSegment>,
    val isSeekableFast: Boolean
)

/**
 * Compact binary file cache under [cacheDir] (production: `noBackupFilesDir/audio_profiles`)
 * keyed by SHA-256 file fingerprint + algorithm version + detection mode, with LRU eviction.
 */
class AudioProfileCacheStore(
    private val cacheDir: File,
    private val maxCacheBytes: Long = DEFAULT_MAX_CACHE_BYTES,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val mutex = Mutex()

    suspend fun read(request: AudioAnalysisRequest): CachedAudioProfile? = mutex.withLock {
        val file = cacheFileFor(request)
        if (!file.isFile) return@withLock null

        val parsed = runCatching {
            DataInputStream(BufferedInputStream(FileInputStream(file))).use { input ->
                val magic = input.readInt()
                if (magic != MAGIC_HEADER) return@runCatching null

                val formatVersion = input.readShort().toInt()
                if (formatVersion != FORMAT_VERSION) return@runCatching null

                val algoVersion = input.readInt()
                if (algoVersion != ALGO_VERSION) return@runCatching null

                val flags = input.readByte().toInt()
                val isRefined = (flags and FLAG_REFINED) != 0
                val isSeekableFast = (flags and FLAG_SEEKABLE_FAST) != 0

                val durationMs = input.readLong()
                val bucketDurationMs = input.readLong()
                val bucketCount = input.readInt()
                if (durationMs <= 0L || bucketDurationMs <= 0L || bucketCount < 0 || bucketCount > MAX_BUCKETS) {
                    return@runCatching null
                }

                val rmsBuckets = FloatArray(bucketCount) {
                    (input.readUnsignedShort().toFloat() / 65535f).coerceIn(0f, 1f)
                }

                val highlightCount = input.readInt()
                if (highlightCount < 0 || highlightCount > MAX_HIGHLIGHTS) {
                    return@runCatching null
                }

                val highlights = ArrayList<HighlightSegment>(highlightCount)
                repeat(highlightCount) {
                    highlights.add(
                        HighlightSegment(
                            index = input.readInt(),
                            startMs = input.readLong(),
                            endMs = input.readLong(),
                            peakScore = input.readFloat(),
                            averageScore = input.readFloat()
                        )
                    )
                }

                CachedAudioProfile(
                    profile = EnergyProfile(
                        durationMs = durationMs,
                        bucketDurationMs = bucketDurationMs,
                        rmsBuckets = rmsBuckets,
                        isRefined = isRefined
                    ),
                    highlights = highlights,
                    isSeekableFast = isSeekableFast
                )
            }
        }.getOrNull()

        if (parsed == null) {
            file.delete()
            return@withLock null
        }

        file.setLastModified(clock())
        parsed
    }

    suspend fun write(
        request: AudioAnalysisRequest,
        profile: EnergyProfile,
        highlights: List<HighlightSegment>,
        isSeekableFast: Boolean
    ) = mutex.withLock {
        if (!cacheDir.exists() && !cacheDir.mkdirs()) {
            return@withLock
        }

        val targetFile = cacheFileFor(request)
        val tempFile = File(cacheDir, "${targetFile.name}.tmp")
        val flags = (if (profile.isRefined) FLAG_REFINED else 0) or
            (if (isSeekableFast) FLAG_SEEKABLE_FAST else 0)

        runCatching {
            DataOutputStream(BufferedOutputStream(FileOutputStream(tempFile))).use { out ->
                out.writeInt(MAGIC_HEADER)
                out.writeShort(FORMAT_VERSION)
                out.writeInt(ALGO_VERSION)
                out.writeByte(flags)
                out.writeLong(profile.durationMs)
                out.writeLong(profile.bucketDurationMs)
                out.writeInt(profile.rmsBuckets.size)
                for (value in profile.rmsBuckets) {
                    val quantized = (value.coerceIn(0f, 1f) * 65535f).roundToInt().coerceIn(0, 65535)
                    out.writeShort(quantized)
                }
                out.writeInt(highlights.size)
                for (segment in highlights) {
                    out.writeInt(segment.index)
                    out.writeLong(segment.startMs)
                    out.writeLong(segment.endMs)
                    out.writeFloat(segment.peakScore)
                    out.writeFloat(segment.averageScore)
                }
                out.flush()
            }
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.delete()
                return@withLock
            }
            targetFile.setLastModified(clock())
            evictIfNeededLocked(protectedFile = targetFile)
        }.onFailure {
            tempFile.delete()
        }
    }

    suspend fun clearCache() = mutex.withLock {
        cacheDir.listFiles()?.forEach { child ->
            if (child.isFile) {
                child.delete()
            }
        }
    }

    private fun evictIfNeededLocked(protectedFile: File) {
        val entries = cacheDir.listFiles { file ->
            file.isFile && file.name.endsWith(CACHE_FILE_SUFFIX)
        } ?: return

        var totalBytes = entries.sumOf { it.length() }
        if (totalBytes <= maxCacheBytes) return

        val evictCandidates = entries
            .filter { it.absolutePath != protectedFile.absolutePath }
            .sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name })

        for (candidate in evictCandidates) {
            if (totalBytes <= maxCacheBytes) break
            val size = candidate.length()
            if (candidate.delete()) {
                totalBytes -= size
            }
        }
    }

    private fun cacheFileFor(request: AudioAnalysisRequest): File {
        val key = "${request.sourceKey}|${request.fileSize}|${request.lastModified}|" +
            "$ALGO_VERSION|${request.detectionMode.name}"
        return File(cacheDir, "${sha256Hex(key)}$CACHE_FILE_SUFFIX")
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        val hex = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val unsigned = byte.toInt() and 0xFF
            if (unsigned < 0x10) hex.append('0')
            hex.append(Integer.toHexString(unsigned))
        }
        return hex.toString()
    }

    companion object {
        const val ALGO_VERSION = 1
        const val DEFAULT_MAX_CACHE_BYTES = 50L * 1024L * 1024L

        private const val MAGIC_HEADER = 0x424D4150 // "BMAP"
        private const val FORMAT_VERSION = 1
        private const val FLAG_REFINED = 1 shl 0
        private const val FLAG_SEEKABLE_FAST = 1 shl 1
        private const val CACHE_FILE_SUFFIX = ".bin"
        private const val MAX_BUCKETS = 200_000
        private const val MAX_HIGHLIGHTS = 10_000
    }
}
