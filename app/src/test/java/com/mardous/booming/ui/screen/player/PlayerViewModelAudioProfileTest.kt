package com.mardous.booming.ui.screen.player

import com.mardous.booming.core.model.audioprofile.AudioProfileState
import com.mardous.booming.core.model.audioprofile.HighlightDetectionMode
import com.mardous.booming.core.model.audioprofile.SeekBarStyle
import com.mardous.booming.data.local.audioprofile.AudioAnalysisRequest
import com.mardous.booming.data.local.audioprofile.AudioFrameSource
import com.mardous.booming.data.local.audioprofile.AudioProfileCacheStore
import com.mardous.booming.data.local.audioprofile.AudioProfileRepository
import com.mardous.booming.data.local.audioprofile.CoarseDecodeResult
import com.mardous.booming.data.local.audioprofile.PcmChunkConsumer
import com.mardous.booming.data.local.audioprofile.PcmSampleDecoder
import com.mardous.booming.data.local.audioprofile.RefinedDecodeResult
import com.mardous.booming.data.model.Song
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

class PlayerViewModelAudioProfileTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `emits Idle with zero decode calls when seekbar style is not Waveform or song is empty`() = runBlocking {
        val decodeCalls = AtomicInteger(0)
        val source = object : AudioFrameSource {
            override suspend fun decodeCoarse(
                request: AudioAnalysisRequest,
                anchorCount: Int,
                onChunk: PcmChunkConsumer
            ): CoarseDecodeResult {
                decodeCalls.incrementAndGet()
                return CoarseDecodeResult(request.durationMs, seekable = false)
            }

            override suspend fun decodeRefined(
                request: AudioAnalysisRequest,
                isSeekableFast: Boolean,
                bucketDurationMs: Long,
                onChunk: PcmChunkConsumer,
                onProgressFraction: (Float) -> Unit
            ): RefinedDecodeResult {
                decodeCalls.incrementAndGet()
                return RefinedDecodeResult(request.durationMs, completed = true)
            }
        }
        val repo = AudioProfileRepository(
            frameSource = source,
            cacheStore = AudioProfileCacheStore(tempFolder.newFolder("cache")),
            analysisDispatcher = Dispatchers.Default
        )

        val song1 = testSong(id = 10L, durationMs = 180_000L)
        val songFlow = MutableStateFlow<Song>(Song.emptySong)
        val styleFlow = MutableStateFlow(SeekBarStyle.Standard)
        val modeFlow = MutableStateFlow(HighlightDetectionMode.AsmrBinaural)

        val collected = mutableListOf<AudioProfileState>()
        val job = launch {
            PlayerViewModel.buildAudioProfileStateFlow(songFlow, styleFlow, modeFlow, repo)
                .collect { collected.add(it) }
        }

        delay(80)
        songFlow.value = song1
        delay(80)
        styleFlow.value = SeekBarStyle.Squiggly
        delay(80)
        songFlow.value = Song.emptySong
        styleFlow.value = SeekBarStyle.Waveform
        delay(80)

        job.cancel()
        assertEquals(0, decodeCalls.get())
        assertTrue(collected.isNotEmpty())
        assertTrue(collected.all { it is AudioProfileState.Idle })
    }

    @Test
    fun `song switch cancels in-flight decode immediately and switches to new track`() = runBlocking {
        val song1Started = CompletableDeferred<Unit>()
        val song1Cancelled = CompletableDeferred<Unit>()
        val song2Finished = CompletableDeferred<Unit>()

        val source = object : AudioFrameSource {
            override suspend fun decodeCoarse(
                request: AudioAnalysisRequest,
                anchorCount: Int,
                onChunk: PcmChunkConsumer
            ): CoarseDecodeResult = CoarseDecodeResult(request.durationMs, seekable = false)

            override suspend fun decodeRefined(
                request: AudioAnalysisRequest,
                isSeekableFast: Boolean,
                bucketDurationMs: Long,
                onChunk: PcmChunkConsumer,
                onProgressFraction: (Float) -> Unit
            ): RefinedDecodeResult {
                if (request.songId == 1L) {
                    song1Started.complete(Unit)
                    try {
                        delay(10_000)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        song1Cancelled.complete(Unit)
                        throw e
                    }
                } else if (request.songId == 2L) {
                    val buf = ByteBuffer.allocate(8 * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
                    repeat(8 * 2) { buf.putShort(1500) }
                    buf.flip()
                    onChunk.onChunk(0L, 8_000, 2, PcmSampleDecoder.ENCODING_PCM_16BIT, buf)
                    song2Finished.complete(Unit)
                }
                return RefinedDecodeResult(request.durationMs, completed = true)
            }
        }

        val repo = AudioProfileRepository(
            frameSource = source,
            cacheStore = AudioProfileCacheStore(tempFolder.newFolder("cache_switch")),
            analysisDispatcher = Dispatchers.Default
        )
        val songFlow = MutableStateFlow(testSong(id = 1L, durationMs = 120_000L))
        val styleFlow = MutableStateFlow(SeekBarStyle.Waveform)
        val modeFlow = MutableStateFlow(HighlightDetectionMode.AsmrBinaural)

        val collected = mutableListOf<AudioProfileState>()
        val job = launch {
            PlayerViewModel.buildAudioProfileStateFlow(songFlow, styleFlow, modeFlow, repo)
                .collect { collected.add(it) }
        }

        song1Started.await()
        songFlow.value = testSong(id = 2L, durationMs = 120_000L)
        song1Cancelled.await()
        song2Finished.await()
        delay(80)
        job.cancel()

        assertTrue(song1Cancelled.isCompleted)
        val finalReady = collected.lastOrNull { it is AudioProfileState.Ready } as? AudioProfileState.Ready
        assertEquals(2L, finalReady?.songId)
    }

    private fun testSong(id: Long, durationMs: Long): Song = Song(
        id = id,
        data = "/storage/emulated/0/Music/track_$id.flac",
        title = "Track $id",
        trackNumber = 1,
        year = 2026,
        size = 123_456L,
        duration = durationMs,
        dateAdded = 1L,
        rawDateModified = 1L,
        albumId = 1L,
        albumName = "Album",
        artistId = 1L,
        artistName = "Artist",
        albumArtistName = null,
        genreName = null
    )
}
