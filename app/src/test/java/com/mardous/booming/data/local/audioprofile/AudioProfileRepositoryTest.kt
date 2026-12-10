package com.mardous.booming.data.local.audioprofile

import com.mardous.booming.core.model.audioprofile.AudioProfileState
import com.mardous.booming.core.model.audioprofile.HighlightDetectionMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class AudioProfileRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `seekable long track progresses from Loading to Stage 1 coarse Ready to Stage 2 refined Ready`() = runBlocking {
        val durationMs = 20 * 60_000L // 20 minutes
        val sampleRate = 8_000
        val source = SyntheticAudioFrameSource(
            durationMs = durationMs,
            sampleRate = sampleRate,
            channels = 2,
            seekable = true,
            isSeekableFast = false
        ) { timeSec ->
            // Baseline quiet noise/tone plus a 90s binaural highlight at 10:00..11:30
            if (timeSec in 600.0..690.0) {
                val sample = (0.45 * sin(2.0 * PI * 2500.0 * timeSec)).toFloat()
                sample to 0f
            } else {
                val base = (0.04 * sin(2.0 * PI * 180.0 * timeSec)).toFloat()
                base to base
            }
        }
        val cacheStore = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles"))
        val repository = AudioProfileRepository(
            frameSource = source,
            cacheStore = cacheStore,
            analysisDispatcher = Dispatchers.Unconfined
        )

        val request = AudioAnalysisRequest(
            songId = 42L,
            sourceKey = "content://media/external/audio/media/42",
            uriString = "content://media/external/audio/media/42",
            filePath = "/storage/emulated/0/Music/asmr.flac",
            durationMs = durationMs,
            fileSize = 1_500_000_000L,
            lastModified = 1_700_000_000L,
            detectionMode = HighlightDetectionMode.AsmrBinaural
        )

        val states = repository.observeProfile(request).toList()

        assertEquals(3, states.size)
        assertEquals(AudioProfileState.Loading(42L), states[0])

        val coarse = states[1] as AudioProfileState.Ready
        assertEquals(42L, coarse.songId)
        assertTrue(coarse.isRefining)
        assertFalse(coarse.profile.isRefined)
        assertEquals(1_000L, coarse.profile.bucketDurationMs)
        assertEquals(1_200, coarse.profile.rmsBuckets.size)

        val refined = states[2] as AudioProfileState.Ready
        assertEquals(42L, refined.songId)
        assertFalse(refined.isRefining)
        assertTrue(refined.profile.isRefined)
        assertEquals(1_000L, refined.profile.bucketDurationMs)
        assertEquals(1_200, refined.profile.rmsBuckets.size)
        assertTrue(refined.highlights.isNotEmpty())
        assertEquals(1, source.coarseCalls)
        assertEquals(1, source.refinedCalls)
    }

    @Test
    fun `unreadable or empty audio source emits Loading then Unavailable`() = runBlocking {
        val source = SyntheticAudioFrameSource(
            durationMs = 0L,
            sampleRate = 8_000,
            channels = 2,
            seekable = false,
            isSeekableFast = false,
            emitAnyChunks = false
        ) { 0f to 0f }
        val cacheStore = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles"))
        val repository = AudioProfileRepository(
            frameSource = source,
            cacheStore = cacheStore,
            analysisDispatcher = Dispatchers.Unconfined
        )

        val request = AudioAnalysisRequest(
            songId = 99L,
            sourceKey = "missing://99",
            uriString = "missing://99",
            filePath = "",
            durationMs = 60_000L,
            fileSize = 1234L,
            lastModified = 100L,
            detectionMode = HighlightDetectionMode.AsmrBinaural
        )

        val states = repository.observeProfile(request).toList()

        assertEquals(
            listOf(AudioProfileState.Loading(99L), AudioProfileState.Unavailable(99L)),
            states
        )
    }

    @Test
    fun `non-seekable long track falls back to single-stage streaming with progressive updates`() = runBlocking {
        val durationMs = 15 * 60_000L // 15 minutes
        val source = SyntheticAudioFrameSource(
            durationMs = durationMs,
            sampleRate = 8_000,
            channels = 2,
            seekable = false,
            isSeekableFast = false
        ) { timeSec ->
            if (timeSec in 300.0..390.0) {
                (0.5 * sin(2.0 * PI * 3000.0 * timeSec)).toFloat() to 0f
            } else {
                val base = (0.04 * sin(2.0 * PI * 150.0 * timeSec)).toFloat()
                base to base
            }
        }
        val cacheStore = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles"))
        val repository = AudioProfileRepository(
            frameSource = source,
            cacheStore = cacheStore,
            analysisDispatcher = Dispatchers.Unconfined
        )

        val request = AudioAnalysisRequest(
            songId = 55L,
            sourceKey = "content://media/external/audio/media/55",
            uriString = "content://media/external/audio/media/55",
            filePath = "/storage/emulated/0/Music/nonseekable.ogg",
            durationMs = durationMs,
            fileSize = 42_000_000L,
            lastModified = 1_700_000_100L,
            detectionMode = HighlightDetectionMode.AsmrBinaural
        )

        val states = repository.observeProfile(request).toList()

        assertEquals(1, source.coarseCalls)
        assertEquals(1, source.refinedCalls)
        assertEquals(AudioProfileState.Loading(55L), states.first())

        val intermediateUpdates = states.drop(1).dropLast(1)
        assertTrue("Expected at least one progressive streaming update", intermediateUpdates.isNotEmpty())
        assertTrue(intermediateUpdates.all { it is AudioProfileState.Ready && it.isRefining && !it.profile.isRefined })

        val finalState = states.last() as AudioProfileState.Ready
        assertFalse(finalState.isRefining)
        assertTrue(finalState.profile.isRefined)
        assertTrue(finalState.highlights.isNotEmpty())
    }

    @Test
    fun `short track under 5 minutes skips Stage 1 coarse seek sampling`() = runBlocking {
        val durationMs = 4 * 60_000L // 4 minutes
        val source = SyntheticAudioFrameSource(
            durationMs = durationMs,
            sampleRate = 8_000,
            channels = 2,
            seekable = true,
            isSeekableFast = true
        ) { timeSec ->
            val v = (0.3 * sin(2.0 * PI * 440.0 * timeSec)).toFloat()
            v to v
        }
        val cacheStore = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles"))
        val repository = AudioProfileRepository(
            frameSource = source,
            cacheStore = cacheStore,
            analysisDispatcher = Dispatchers.Unconfined
        )

        val request = AudioAnalysisRequest(
            songId = 12L,
            sourceKey = "content://media/external/audio/media/12",
            uriString = "content://media/external/audio/media/12",
            filePath = "/storage/emulated/0/Music/short_song.flac",
            durationMs = durationMs,
            fileSize = 25_000_000L,
            lastModified = 1_700_000_200L,
            detectionMode = HighlightDetectionMode.AsmrBinaural
        )

        val states = repository.observeProfile(request).toList()

        assertEquals(0, source.coarseCalls)
        assertEquals(1, source.refinedCalls)
        assertEquals(2, states.size)
        assertEquals(AudioProfileState.Loading(12L), states[0])
        val ready = states[1] as AudioProfileState.Ready
        assertFalse(ready.isRefining)
        assertTrue(ready.profile.isRefined)
        assertEquals(240, ready.profile.rmsBuckets.size)
    }

    @Test
    fun `16-bit, 24-bit packed, 32-bit int, and 32-bit float PCM produce equivalent profiles and highlights`() = runBlocking {
        val durationMs = 20 * 60_000L
        val encodings = listOf(
            PcmSampleDecoder.ENCODING_PCM_16BIT,
            PcmSampleDecoder.ENCODING_PCM_24BIT_PACKED,
            PcmSampleDecoder.ENCODING_PCM_32BIT,
            PcmSampleDecoder.ENCODING_PCM_FLOAT
        )

        val results = encodings.mapIndexed { idx, encoding ->
            val source = SyntheticAudioFrameSource(
                durationMs = durationMs,
                sampleRate = 8_000,
                channels = 2,
                seekable = true,
                isSeekableFast = false,
                pcmEncoding = encoding
            ) { timeSec ->
                when {
                    timeSec in 300.0..380.0 -> {
                        val ear = (0.40 * sin(2.0 * PI * 3200.0 * timeSec)).toFloat()
                        ear to 0f
                    }
                    timeSec in 700.0..760.0 -> {
                        val ear = (0.35 * sin(2.0 * PI * 2800.0 * timeSec)).toFloat()
                        0f to ear
                    }
                    else -> {
                        val floor = (0.04 * sin(2.0 * PI * 160.0 * timeSec)).toFloat()
                        floor to floor
                    }
                }
            }
            val cacheStore = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles_pcm_$idx"))
            val repo = AudioProfileRepository(source, cacheStore, Dispatchers.Unconfined)
            val req = AudioAnalysisRequest(
                songId = 100L + idx,
                sourceKey = "pcm://$idx",
                uriString = "pcm://$idx",
                filePath = "",
                durationMs = durationMs,
                fileSize = 10_000L,
                lastModified = 1_000L,
                detectionMode = HighlightDetectionMode.AsmrBinaural
            )
            repo.observeProfile(req).toList().last() as AudioProfileState.Ready
        }

        val baseline = results.first()
        assertEquals(2, baseline.highlights.size)

        for (other in results.drop(1)) {
            assertEquals(baseline.profile.rmsBuckets.size, other.profile.rmsBuckets.size)
            for (i in baseline.profile.rmsBuckets.indices) {
                assertEquals(
                    "RMS bucket mismatch at $i",
                    baseline.profile.rmsBuckets[i],
                    other.profile.rmsBuckets[i],
                    1e-3f
                )
            }
            assertEquals(baseline.highlights.size, other.highlights.size)
            for (i in baseline.highlights.indices) {
                assertEquals(baseline.highlights[i].startMs, other.highlights[i].startMs)
                assertEquals(baseline.highlights[i].endMs, other.highlights[i].endMs)
                assertEquals(baseline.highlights[i].peakScore, other.highlights[i].peakScore, 1e-3f)
            }
        }
    }

    @Test
    fun `cache hit returns Ready immediately without decoding and invalidates on metadata or mode change`() = runBlocking {
        val durationMs = 15 * 60_000L
        var decodeRuns = 0
        val source = SyntheticAudioFrameSource(
            durationMs = durationMs,
            sampleRate = 8_000,
            channels = 2,
            seekable = true,
            isSeekableFast = false
        ) { timeSec ->
            if (timeSec in 300.0..370.0) {
                (0.45 * sin(2.0 * PI * 3000.0 * timeSec)).toFloat() to 0f
            } else {
                val base = (0.04 * sin(2.0 * PI * 150.0 * timeSec)).toFloat()
                base to base
            }
        }
        val cacheDir = tempFolder.newFolder("profiles_cache")
        val cacheStore = AudioProfileCacheStore(cacheDir = cacheDir)
        val repository = AudioProfileRepository(source, cacheStore, Dispatchers.Unconfined)

        val request = AudioAnalysisRequest(
            songId = 7L,
            sourceKey = "content://media/7",
            uriString = "content://media/7",
            filePath = "/music/7.flac",
            durationMs = durationMs,
            fileSize = 2_000_000_000L,
            lastModified = 100_000L,
            detectionMode = HighlightDetectionMode.AsmrBinaural
        )

        val firstStates = repository.observeProfile(request).toList()
        val firstFinal = firstStates.last() as AudioProfileState.Ready
        assertEquals(1, source.coarseCalls)
        assertEquals(1, source.refinedCalls)
        decodeRuns = source.coarseCalls + source.refinedCalls

        // Second open -> immediate refined cache hit with zero decode calls
        val cachedStates = repository.observeProfile(request).toList()
        assertEquals(1, cachedStates.size)
        val hit = cachedStates.single() as AudioProfileState.Ready
        assertFalse(hit.isRefining)
        assertTrue(hit.profile.isRefined)
        assertEquals(firstFinal.highlights.size, hit.highlights.size)
        for (i in firstFinal.profile.rmsBuckets.indices) {
            assertEquals(firstFinal.profile.rmsBuckets[i], hit.profile.rmsBuckets[i], 1e-4f)
        }
        assertEquals(decodeRuns, source.coarseCalls + source.refinedCalls)

        // File size change -> cache miss & re-decode
        val resizedStates = repository.observeProfile(request.copy(fileSize = 2_000_000_001L)).toList()
        assertEquals(3, resizedStates.size)
        assertEquals(2, source.coarseCalls)

        // Modified timestamp change -> cache miss & re-decode
        val touchedStates = repository.observeProfile(request.copy(lastModified = 100_001L)).toList()
        assertEquals(3, touchedStates.size)
        assertEquals(3, source.coarseCalls)

        // Detection mode change -> cache miss & re-decode
        val modeChangedStates = repository.observeProfile(
            request.copy(detectionMode = HighlightDetectionMode.GeneralLoudness)
        ).toList()
        assertEquals(3, modeChangedStates.size)
        assertEquals(4, source.coarseCalls)
    }

    @Test
    fun `reopening interrupted coarse cache emits Ready isRefining true immediately and skips Stage 1`() = runBlocking {
        val durationMs = 20 * 60_000L
        var abortStage2 = true
        val baseSource = SyntheticAudioFrameSource(
            durationMs = durationMs,
            sampleRate = 8_000,
            channels = 2,
            seekable = true,
            isSeekableFast = false
        ) { timeSec ->
            if (timeSec in 400.0..480.0) {
                (0.45 * sin(2.0 * PI * 3000.0 * timeSec)).toFloat() to 0f
            } else {
                val base = (0.04 * sin(2.0 * PI * 150.0 * timeSec)).toFloat()
                base to base
            }
        }
        val interruptingSource = object : AudioFrameSource {
            override suspend fun decodeCoarse(
                request: AudioAnalysisRequest,
                anchorCount: Int,
                onChunk: PcmChunkConsumer
            ): CoarseDecodeResult = baseSource.decodeCoarse(request, anchorCount, onChunk)

            override suspend fun decodeRefined(
                request: AudioAnalysisRequest,
                isSeekableFast: Boolean,
                bucketDurationMs: Long,
                onChunk: PcmChunkConsumer,
                onProgressFraction: (Float) -> Unit
            ): RefinedDecodeResult {
                if (abortStage2) {
                    throw kotlinx.coroutines.CancellationException("Simulated track switch")
                }
                return baseSource.decodeRefined(request, isSeekableFast, bucketDurationMs, onChunk, onProgressFraction)
            }
        }

        val cacheStore = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles_resume"))
        val repository = AudioProfileRepository(interruptingSource, cacheStore, Dispatchers.Unconfined)
        val request = AudioAnalysisRequest(
            songId = 88L,
            sourceKey = "content://media/88",
            uriString = "content://media/88",
            filePath = "",
            durationMs = durationMs,
            fileSize = 500_000L,
            lastModified = 100L
        )

        val interruptedEmissions = mutableListOf<AudioProfileState>()
        try {
            repository.observeProfile(request).collect { interruptedEmissions.add(it) }
        } catch (_: kotlinx.coroutines.CancellationException) {
            // Expected cancellation during Stage 2
        }
        assertEquals(2, interruptedEmissions.size)
        assertEquals(AudioProfileState.Loading(88L), interruptedEmissions[0])
        assertTrue((interruptedEmissions[1] as AudioProfileState.Ready).isRefining)
        assertEquals(1, baseSource.coarseCalls)

        // Reopen with Stage 2 allowed -> skips Stage 1, immediately emits coarse Ready, then refined Ready
        abortStage2 = false
        val resumedStates = repository.observeProfile(request).toList()
        assertEquals(1, baseSource.coarseCalls)
        assertEquals(1, baseSource.refinedCalls)
        assertEquals(2, resumedStates.size)
        val firstResumed = resumedStates[0] as AudioProfileState.Ready
        assertTrue(firstResumed.isRefining)
        assertFalse(firstResumed.profile.isRefined)
        val finalResumed = resumedStates[1] as AudioProfileState.Ready
        assertFalse(finalResumed.isRefining)
        assertTrue(finalResumed.profile.isRefined)
    }

    @Test
    fun `cache enforces LRU byte cap and clearCache removes all entries`() = runBlocking {
        assertEquals(50L * 1024L * 1024L, AudioProfileCacheStore.DEFAULT_MAX_CACHE_BYTES)

        val durationMs = 4 * 60_000L // ~530 bytes per cache file (240 buckets * 2 + header)
        var now = 1_000L
        val cacheDir = tempFolder.newFolder("profiles_lru")
        // Cap at 1_200 bytes so max 2 entries (~530 bytes each) can coexist
        val cacheStore = AudioProfileCacheStore(
            cacheDir = cacheDir,
            maxCacheBytes = 1_200L,
            clock = { now += 1_000L; now }
        )
        val source = SyntheticAudioFrameSource(
            durationMs = durationMs,
            sampleRate = 8_000,
            channels = 1,
            seekable = false,
            isSeekableFast = false
        ) { timeSec ->
            val v = (0.2 * sin(2.0 * PI * 300.0 * timeSec)).toFloat()
            v to v
        }
        val repository = AudioProfileRepository(source, cacheStore, Dispatchers.Unconfined)

        fun req(id: Long) = AudioAnalysisRequest(
            songId = id,
            sourceKey = "lru://$id",
            uriString = "lru://$id",
            filePath = "",
            durationMs = durationMs,
            fileSize = id * 1000L,
            lastModified = 1_000L
        )

        // Write entry 1, then entry 2
        repository.observeProfile(req(1)).toList()
        repository.observeProfile(req(2)).toList()
        assertEquals(2, source.refinedCalls)

        // Access entry 1 so entry 2 becomes least-recently-used
        repository.observeProfile(req(1)).toList()
        assertEquals(2, source.refinedCalls)

        // Write entry 3 -> exceeds 1_200 bytes -> evicts entry 2 (LRU), preserves entry 1 & 3
        repository.observeProfile(req(3)).toList()
        assertEquals(3, source.refinedCalls)

        // Entry 1 should still be cached
        repository.observeProfile(req(1)).toList()
        assertEquals(3, source.refinedCalls)

        // Entry 2 was evicted, so observing it forces re-decode
        repository.observeProfile(req(2)).toList()
        assertEquals(4, source.refinedCalls)

        // clearCache deletes everything -> observing entry 2 again forces re-decode
        repository.clearCache()
        assertEquals(0, cacheDir.listFiles()?.count { it.isFile } ?: 0)
        repository.observeProfile(req(2)).toList()
        assertEquals(5, source.refinedCalls)
    }

    @Test
    fun `ASMR Binaural prefers moderate stereo HF triggers over loud center talking while General Loudness prefers loudness`() = runBlocking {
        val durationMs = 20 * 60_000L
        val source = SyntheticAudioFrameSource(
            durationMs = durationMs,
            sampleRate = 8_000,
            channels = 2,
            seekable = false,
            isSeekableFast = false
        ) { timeSec ->
            when {
                // Loud center-panned speech (L == R, low frequency)
                timeSec in 180.0..270.0 -> {
                    val voice = (0.75 * sin(2.0 * PI * 220.0 * timeSec)).toFloat()
                    voice to voice
                }
                // Moderate binaural HF trigger (left ear only, high frequency)
                timeSec in 600.0..690.0 -> {
                    val trigger = (0.28 * sin(2.0 * PI * 3_000.0 * timeSec)).toFloat()
                    trigger to 0f
                }
                else -> {
                    val base = (0.04 * sin(2.0 * PI * 150.0 * timeSec)).toFloat()
                    base to base
                }
            }
        }
        val cacheStore = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles_binaural"))
        val repository = AudioProfileRepository(source, cacheStore, Dispatchers.Unconfined)

        val baseRequest = AudioAnalysisRequest(
            songId = 200L,
            sourceKey = "binaural://200",
            uriString = "binaural://200",
            filePath = "",
            durationMs = durationMs,
            fileSize = 100_000L,
            lastModified = 1L,
            detectionMode = HighlightDetectionMode.AsmrBinaural
        )

        val asmrReady = repository.observeProfile(baseRequest).toList().last() as AudioProfileState.Ready
        assertEquals(1, asmrReady.highlights.size)
        val binauralHighlight = asmrReady.highlights.single()
        assertTrue(
            "Expected binaural trigger around 600s..690s, got $binauralHighlight",
            binauralHighlight.startMs in 595_000L..605_000L &&
                binauralHighlight.endMs in 685_000L..695_000L
        )

        val loudnessReady = repository.observeProfile(
            baseRequest.copy(detectionMode = HighlightDetectionMode.GeneralLoudness)
        ).toList().last() as AudioProfileState.Ready
        assertTrue(loudnessReady.highlights.isNotEmpty())
        val topLoudness = loudnessReady.highlights.maxBy { it.peakScore }
        assertTrue(
            "Expected GeneralLoudness top highlight around loud talking 180s..270s, got $topLoudness",
            topLoudness.startMs in 175_000L..185_000L &&
                topLoudness.endMs in 265_000L..275_000L
        )
    }

    @Test
    fun `ASMR Binaural degrades gracefully to loudness and HF on mono tracks`() = runBlocking {
        val durationMs = 20 * 60_000L
        val source = SyntheticAudioFrameSource(
            durationMs = durationMs,
            sampleRate = 8_000,
            channels = 1,
            seekable = false,
            isSeekableFast = false
        ) { timeSec ->
            if (timeSec in 400.0..480.0) {
                val trigger = (0.45 * sin(2.0 * PI * 3_000.0 * timeSec)).toFloat()
                trigger to trigger
            } else {
                val base = (0.04 * sin(2.0 * PI * 150.0 * timeSec)).toFloat()
                base to base
            }
        }
        val cacheStore = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles_mono"))
        val repository = AudioProfileRepository(source, cacheStore, Dispatchers.Unconfined)

        val ready = repository.observeProfile(
            AudioAnalysisRequest(
                songId = 201L,
                sourceKey = "mono://201",
                uriString = "mono://201",
                filePath = "",
                durationMs = durationMs,
                fileSize = 50_000L,
                lastModified = 1L,
                detectionMode = HighlightDetectionMode.AsmrBinaural
            )
        ).toList().last() as AudioProfileState.Ready

        assertEquals(1, ready.highlights.size)
        assertTrue(ready.highlights.single().startMs in 395_000L..405_000L)
        assertTrue(ready.highlights.single().endMs in 475_000L..485_000L)
    }

    @Test
    fun `Transient Spikes under 30s are rejected while adjacent highlights merge within 25s gap`() = runBlocking {
        val durationMs = 20 * 60_000L
        val source = SyntheticAudioFrameSource(
            durationMs = durationMs,
            sampleRate = 8_000,
            channels = 2,
            seekable = false,
            isSeekableFast = false
        ) { timeSec ->
            val active = when {
                // 2s transient pop -> rejected
                timeSec in 40.0..42.0 -> 0.90
                // 20s short burst -> rejected (< 30s)
                timeSec in 80.0..100.0 -> 0.50
                // Two 20s bursts separated by 20s gap (<= 25s) -> merge into ~60s segment (160..220)
                timeSec in 160.0..180.0 -> 0.45
                timeSec in 200.0..220.0 -> 0.45
                // Two 35s segments separated by 35s gap (> 25s) -> remain separate (350..385, 420..455)
                timeSec in 350.0..385.0 -> 0.45
                timeSec in 420.0..455.0 -> 0.45
                // 3s micro-spike (< 5s) separated by 15s from a 40s segment -> micro-spike dropped before merging
                timeSec in 600.0..603.0 -> 0.65
                timeSec in 618.0..658.0 -> 0.45
                else -> 0.0
            }
            if (active > 0.0) {
                (active * sin(2.0 * PI * 3_000.0 * timeSec)).toFloat() to 0f
            } else {
                val floor = (0.04 * sin(2.0 * PI * 150.0 * timeSec)).toFloat()
                floor to floor
            }
        }
        val cacheStore = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles_seg"))
        val repository = AudioProfileRepository(source, cacheStore, Dispatchers.Unconfined)

        val ready = repository.observeProfile(
            AudioAnalysisRequest(
                songId = 202L,
                sourceKey = "seg://202",
                uriString = "seg://202",
                filePath = "",
                durationMs = durationMs,
                fileSize = 60_000L,
                lastModified = 1L,
                detectionMode = HighlightDetectionMode.AsmrBinaural
            )
        ).toList().last() as AudioProfileState.Ready

        val highlights = ready.highlights
        assertEquals("Expected 4 segments, got $highlights", 4, highlights.size)
        assertEquals(listOf(1, 2, 3, 4), highlights.map { it.index })

        // Merged segment 160s..220s
        assertTrue(highlights[0].startMs in 155_000L..165_000L)
        assertTrue(highlights[0].endMs in 215_000L..225_000L)
        assertTrue(highlights[0].durationMs >= 30_000L)

        // Separate segments around 350s..385s and 420s..455s
        assertTrue(highlights[1].startMs in 345_000L..355_000L)
        assertTrue(highlights[1].endMs in 380_000L..390_000L)
        assertTrue(highlights[2].startMs in 415_000L..425_000L)
        assertTrue(highlights[2].endMs in 450_000L..460_000L)

        // Segment 4 starts around 618s (3s micro-spike at 600s was dropped prior to merging)
        assertTrue(
            "Expected micro-spike at 600s to be dropped before merge, got ${highlights[3]}",
            highlights[3].startMs >= 612_000L && highlights[3].endMs in 653_000L..663_000L
        )
    }

    @Test
    fun `flat track emits empty highlights and over-2h tracks use 2000ms buckets`() = runBlocking {
        val flatDurationMs = 20 * 60_000L
        val flatSource = SyntheticAudioFrameSource(
            durationMs = flatDurationMs,
            sampleRate = 8_000,
            channels = 2,
            seekable = false,
            isSeekableFast = false
        ) { timeSec ->
            val v = (0.40 * sin(2.0 * PI * 440.0 * timeSec)).toFloat()
            v to v
        }
        val flatCache = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles_flat"))
        val flatRepo = AudioProfileRepository(flatSource, flatCache, Dispatchers.Unconfined)
        val flatReady = flatRepo.observeProfile(
            AudioAnalysisRequest(
                songId = 203L,
                sourceKey = "flat://203",
                uriString = "flat://203",
                filePath = "",
                durationMs = flatDurationMs,
                fileSize = 10_000L,
                lastModified = 1L
            )
        ).toList().last() as AudioProfileState.Ready
        assertTrue("Flat track must emit no highlights", flatReady.highlights.isEmpty())

        // > 2h track (2h 30m = 9_000_000L ms) -> 2_000L ms buckets (4_500 buckets)
        val longDurationMs = 150 * 60_000L
        val longSource = object : AudioFrameSource {
            override suspend fun decodeCoarse(
                request: AudioAnalysisRequest,
                anchorCount: Int,
                onChunk: PcmChunkConsumer
            ): CoarseDecodeResult {
                val buf = ByteBuffer.allocate(8 * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
                repeat(8 * 2) { buf.putShort(2000) }
                buf.flip()
                onChunk.onChunk(0L, 8_000, 2, PcmSampleDecoder.ENCODING_PCM_16BIT, buf)
                return CoarseDecodeResult(
                    durationMs = longDurationMs,
                    seekable = true,
                    isSeekableFast = true
                )
            }

            override suspend fun decodeRefined(
                request: AudioAnalysisRequest,
                isSeekableFast: Boolean,
                bucketDurationMs: Long,
                onChunk: PcmChunkConsumer,
                onProgressFraction: (Float) -> Unit
            ): RefinedDecodeResult {
                assertTrue(isSeekableFast)
                assertEquals(2_000L, bucketDurationMs)
                // Emit 1 chunk at t=0 and 1 chunk at t=4500s
                val buf = ByteBuffer.allocate(8 * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
                repeat(8 * 2) { buf.putShort(2000) }
                buf.flip()
                onChunk.onChunk(0L, 8_000, 2, PcmSampleDecoder.ENCODING_PCM_16BIT, buf)
                return RefinedDecodeResult(durationMs = longDurationMs, completed = true)
            }
        }
        val longCache = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles_long"))
        val longRepo = AudioProfileRepository(longSource, longCache, Dispatchers.Unconfined)
        val longReady = longRepo.observeProfile(
            AudioAnalysisRequest(
                songId = 204L,
                sourceKey = "long://204",
                uriString = "long://204",
                filePath = "",
                durationMs = longDurationMs,
                fileSize = 3_000_000_000L,
                lastModified = 1L
            )
        ).toList().last() as AudioProfileState.Ready
        assertEquals(2_000L, longReady.profile.bucketDurationMs)
        assertEquals(4_500, longReady.profile.rmsBuckets.size)
    }

    @Test
    fun `tuned 10s smoothing and contrast cap avoid fragmenting long-form 2000ms-bucket triggers`() {
        val durationMs = 3L * 3_600_000L // 3h -> 2000ms buckets
        val bucketMs = AcousticFeatureExtractor.bucketDurationFor(durationMs)
        assertEquals(2_000L, bucketMs)
        val bucketCount = (durationMs / bucketMs).toInt()

        val rawRms = FloatArray(bucketCount) { 0.08f }
        val rawBinaural = FloatArray(bucketCount) { 0.02f }
        val rawHf = FloatArray(bucketCount) { 0.015f }

        // Mild baseline variation (ambient breathing/whispering) across track
        for (i in 0 until bucketCount step 7) {
            rawRms[i] = 0.14f
            rawBinaural[i] = 0.05f
            rawHf[i] = 0.03f
        }

        // Sustained 3-minute binaural trigger (buckets 1800..1890 = 60m..63m) with brief 4s (2-bucket) dips
        for (b in 1800 until 1890) {
            if (b in 1830..1831 || b in 1860..1861) {
                rawRms[b] = 0.06f
                rawBinaural[b] = 0.01f
                rawHf[b] = 0.01f
            } else {
                rawRms[b] = 0.35f
                rawBinaural[b] = 0.25f
                rawHf[b] = 0.18f
            }
        }

        val extracted = AcousticFeatureExtractor.extractProfileAndHighlights(
            durationMs = durationMs,
            bucketDurationMs = bucketMs,
            rawRms = rawRms,
            rawBinaural = rawBinaural,
            rawHf = rawHf,
            hasStereoChannels = true,
            detectionMode = HighlightDetectionMode.AsmrBinaural,
            isRefined = true
        )

        assertEquals(1, extracted.highlights.size)
        val seg = extracted.highlights.single()
        assertTrue("Expected unified 3-minute highlight, got $seg", seg.durationMs >= 160_000L)
    }

    private class SyntheticAudioFrameSource(
        private val durationMs: Long,
        private val sampleRate: Int,
        private val channels: Int,
        private val seekable: Boolean,
        private val isSeekableFast: Boolean,
        private val emitAnyChunks: Boolean = true,
        private val pcmEncoding: Int = PcmSampleDecoder.ENCODING_PCM_16BIT,
        private val sampleAt: (timeSec: Double) -> Pair<Float, Float>
    ) : AudioFrameSource {

        var coarseCalls = 0
        var refinedCalls = 0

        override suspend fun decodeCoarse(
            request: AudioAnalysisRequest,
            anchorCount: Int,
            onChunk: PcmChunkConsumer
        ): CoarseDecodeResult {
            coarseCalls++
            if (!emitAnyChunks || durationMs <= 0L) {
                return CoarseDecodeResult(durationMs = durationMs, seekable = false)
            }
            if (!seekable) {
                return CoarseDecodeResult(durationMs = durationMs, seekable = false)
            }
            val safeAnchors = anchorCount.coerceAtLeast(1)
            val anchorStepMs = durationMs.toDouble() / safeAnchors.toDouble()
            val windowMs = 200L
            for (i in 0 until safeAnchors) {
                val startMs = (i * anchorStepMs).toLong().coerceIn(0L, (durationMs - windowMs).coerceAtLeast(0L))
                emitWindow(startMs, windowMs, onChunk)
            }
            return CoarseDecodeResult(
                durationMs = durationMs,
                seekable = true,
                isSeekableFast = isSeekableFast
            )
        }

        override suspend fun decodeRefined(
            request: AudioAnalysisRequest,
            isSeekableFast: Boolean,
            bucketDurationMs: Long,
            onChunk: PcmChunkConsumer,
            onProgressFraction: (Float) -> Unit
        ): RefinedDecodeResult {
            refinedCalls++
            if (!emitAnyChunks || durationMs <= 0L) {
                return RefinedDecodeResult(durationMs = durationMs, completed = false)
            }
            val stepMs = 1_000L
            var currentMs = 0L
            while (currentMs < durationMs) {
                val chunkMs = minOf(stepMs, durationMs - currentMs)
                emitWindow(currentMs, chunkMs, onChunk)
                currentMs += chunkMs
                onProgressFraction((currentMs.toDouble() / durationMs.toDouble()).toFloat())
            }
            return RefinedDecodeResult(durationMs = durationMs, completed = true)
        }

        private fun emitWindow(startMs: Long, windowMs: Long, onChunk: PcmChunkConsumer) {
            val frameCount = ((sampleRate.toLong() * windowMs) / 1_000L).toInt().coerceAtLeast(1)
            val bytesPerSample = when (pcmEncoding) {
                PcmSampleDecoder.ENCODING_PCM_16BIT -> 2
                PcmSampleDecoder.ENCODING_PCM_24BIT_PACKED -> 3
                PcmSampleDecoder.ENCODING_PCM_32BIT,
                PcmSampleDecoder.ENCODING_PCM_FLOAT -> 4
                else -> 2
            }
            val buffer = ByteBuffer.allocate(frameCount * channels * bytesPerSample)
                .order(ByteOrder.LITTLE_ENDIAN)
            for (frame in 0 until frameCount) {
                val timeSec = (startMs / 1000.0) + (frame.toDouble() / sampleRate.toDouble())
                val (l, r) = sampleAt(timeSec)
                writeSample(buffer, l)
                if (channels >= 2) {
                    writeSample(buffer, r)
                }
            }
            buffer.flip()
            onChunk.onChunk(
                timestampUs = startMs * 1_000L,
                sampleRate = sampleRate,
                channels = channels,
                pcmEncoding = pcmEncoding,
                buffer = buffer
            )
        }

        private fun writeSample(buffer: ByteBuffer, value: Float) {
            val clamped = value.coerceIn(-1f, 1f)
            when (pcmEncoding) {
                PcmSampleDecoder.ENCODING_PCM_16BIT -> {
                    val s = (clamped * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    buffer.putShort(s.toShort())
                }
                PcmSampleDecoder.ENCODING_PCM_24BIT_PACKED -> {
                    val s = (clamped * 8388607.0).toInt().coerceIn(-8388608, 8388607)
                    buffer.put((s and 0xFF).toByte())
                    buffer.put(((s ushr 8) and 0xFF).toByte())
                    buffer.put(((s ushr 16) and 0xFF).toByte())
                }
                PcmSampleDecoder.ENCODING_PCM_32BIT -> {
                    val s = (clamped * 2147483647.0).toLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                    buffer.putInt(s)
                }
                PcmSampleDecoder.ENCODING_PCM_FLOAT -> {
                    buffer.putFloat(clamped)
                }
            }
        }
    }

    @Test
    fun `strided fast-seek over 2 hours interpolates skipped buckets and avoids zero holes`() = runBlocking {
        val durationMs = 2 * 3_600_000L + 600_000L // 2h 10m -> bucketDurationMs = 2_000L
        val sampleRate = 8_000
        val source = object : AudioFrameSource {
            private val delegate = SyntheticAudioFrameSource(
                durationMs = durationMs,
                sampleRate = sampleRate,
                channels = 2,
                seekable = true,
                isSeekableFast = true
            ) { timeSec ->
                if (timeSec in 3_600.0..3_720.0) {
                    val s = (0.45 * sin(2.0 * PI * 2800.0 * timeSec)).toFloat()
                    s to 0f
                } else {
                    val b = (0.05 * sin(2.0 * PI * 200.0 * timeSec)).toFloat()
                    b to b
                }
            }

            override suspend fun decodeCoarse(
                request: AudioAnalysisRequest,
                anchorCount: Int,
                onChunk: PcmChunkConsumer
            ): CoarseDecodeResult = delegate.decodeCoarse(request, anchorCount, onChunk)

            override suspend fun decodeRefined(
                request: AudioAnalysisRequest,
                isSeekableFast: Boolean,
                bucketDurationMs: Long,
                onChunk: PcmChunkConsumer,
                onProgressFraction: (Float) -> Unit
            ): RefinedDecodeResult {
                // Skip every 4th bucket to simulate SEEK_TO_CLOSEST_SYNC alignment landing outside a bucket
                val stepMs = bucketDurationMs
                var t = 0L
                var idx = 0
                while (t < durationMs) {
                    if (idx % 4 != 2) {
                        val buffer = ByteBuffer.allocate((sampleRate / 4) * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
                        for (f in 0 until sampleRate / 4) {
                            val sec = (t / 1000.0) + f.toDouble() / sampleRate
                            val (l, r) = if (sec in 3_600.0..3_720.0) {
                                (0.45 * sin(2.0 * PI * 2800.0 * sec)).toFloat() to 0f
                            } else {
                                val b = (0.05 * sin(2.0 * PI * 200.0 * sec)).toFloat()
                                b to b
                            }
                            buffer.putShort((l * 32767f).toInt().toShort())
                            buffer.putShort((r * 32767f).toInt().toShort())
                        }
                        buffer.flip()
                        onChunk.onChunk(t * 1_000L, sampleRate, 2, PcmSampleDecoder.ENCODING_PCM_16BIT, buffer)
                    }
                    t += stepMs
                    idx++
                }
                return RefinedDecodeResult(durationMs = durationMs, completed = true)
            }
        }
        val repo = AudioProfileRepository(
            frameSource = source,
            cacheStore = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles")),
            analysisDispatcher = Dispatchers.Unconfined
        )
        val states = repo.observeProfile(
            AudioAnalysisRequest(
                songId = 501L,
                sourceKey = "strided-gap",
                uriString = "content://strided-gap",
                filePath = "/strided.flac",
                durationMs = durationMs,
                fileSize = 2_000_000_000L,
                lastModified = 100L
            )
        ).toList()

        val refined = states.last() as AudioProfileState.Ready
        assertTrue(refined.profile.isRefined)
        assertTrue(refined.profile.rmsBuckets.all { it > 0.01f })
        assertEquals(1, refined.highlights.size)
        assertTrue(refined.highlights.first().startMs in 3_580_000L..3_615_000L)
        assertTrue(refined.highlights.first().endMs in 3_705_000L..3_740_000L)
    }

    @Test
    fun `missing request duration probes actual duration instead of corrupting cache with one bucket`() = runBlocking {
        val actualDurationMs = 120_000L
        val delegate = SyntheticAudioFrameSource(
            durationMs = actualDurationMs,
            sampleRate = 8_000,
            channels = 2,
            seekable = false,
            isSeekableFast = false
        ) { timeSec ->
            val b = (0.2 * sin(2.0 * PI * 300.0 * timeSec)).toFloat()
            b to b
        }
        val probingSource = object : AudioFrameSource {
            override suspend fun probeDurationMs(request: AudioAnalysisRequest): Long = actualDurationMs
            override suspend fun decodeCoarse(
                request: AudioAnalysisRequest,
                anchorCount: Int,
                onChunk: PcmChunkConsumer
            ): CoarseDecodeResult = delegate.decodeCoarse(request, anchorCount, onChunk)
            override suspend fun decodeRefined(
                request: AudioAnalysisRequest,
                isSeekableFast: Boolean,
                bucketDurationMs: Long,
                onChunk: PcmChunkConsumer,
                onProgressFraction: (Float) -> Unit
            ): RefinedDecodeResult = delegate.decodeRefined(request, isSeekableFast, bucketDurationMs, onChunk, onProgressFraction)
        }
        val repo = AudioProfileRepository(
            frameSource = probingSource,
            cacheStore = AudioProfileCacheStore(cacheDir = tempFolder.newFolder("profiles")),
            analysisDispatcher = Dispatchers.Unconfined
        )
        val states = repo.observeProfile(
            AudioAnalysisRequest(
                songId = 502L,
                sourceKey = "zero-duration",
                uriString = "content://zero-duration",
                filePath = "/zero.flac",
                durationMs = 0L,
                fileSize = 5_000_000L,
                lastModified = 100L
            )
        ).toList()

        val refined = states.last() as AudioProfileState.Ready
        assertEquals(actualDurationMs, refined.profile.durationMs)
        assertEquals(120, refined.profile.rmsBuckets.size)
    }
}
