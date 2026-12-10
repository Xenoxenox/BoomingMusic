package com.mardous.booming.data.local.audioprofile

import com.mardous.booming.core.model.audioprofile.AudioProfileState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext

/**
 * Orchestrates two-stage progressive audio analysis, cache lookups/persistence, and cooperative
 * cancellation for [observeProfile].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AudioProfileRepository(
    private val frameSource: AudioFrameSource,
    private val cacheStore: AudioProfileCacheStore,
    private val analysisDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)
) {

    fun observeProfile(request: AudioAnalysisRequest): Flow<AudioProfileState> = channelFlow {
        withContext(analysisDispatcher) {
            if (request.sourceKey.isBlank()) {
                send(AudioProfileState.Unavailable(request.songId))
                return@withContext
            }

            val previousThreadPriority = Thread.currentThread().priority
            try {
                Thread.currentThread().priority = Thread.MIN_PRIORITY
                val cached = cacheStore.read(request)
                if (cached != null && cached.profile.isRefined) {
                    send(
                        AudioProfileState.Ready(
                            songId = request.songId,
                            profile = cached.profile,
                            highlights = cached.highlights,
                            isRefining = false
                        )
                    )
                    return@withContext
                }

                var effectiveDurationMs = request.durationMs
                var effectiveRequest = request
                var isSeekableFast = cached?.isSeekableFast ?: false
                var coarseEmitted = false

                if (cached != null) {
                    effectiveDurationMs = cached.profile.durationMs
                    effectiveRequest = if (effectiveDurationMs > 0L && effectiveRequest.durationMs != effectiveDurationMs) {
                        effectiveRequest.copy(durationMs = effectiveDurationMs)
                    } else {
                        effectiveRequest
                    }
                    coarseEmitted = true
                    send(
                        AudioProfileState.Ready(
                            songId = request.songId,
                            profile = cached.profile,
                            highlights = cached.highlights,
                            isRefining = true
                        )
                    )
                } else {
                    send(AudioProfileState.Loading(request.songId))

                    if (effectiveDurationMs <= 0L) {
                        effectiveDurationMs = frameSource.probeDurationMs(effectiveRequest)
                        if (effectiveDurationMs <= 0L) {
                            send(AudioProfileState.Unavailable(request.songId))
                            return@withContext
                        }
                        effectiveRequest = effectiveRequest.copy(durationMs = effectiveDurationMs)
                    }

                    if (effectiveDurationMs >= COARSE_STAGE_THRESHOLD_MS) {
                        val coarseBucketMs = AcousticFeatureExtractor.bucketDurationFor(effectiveDurationMs)
                        val coarseAccumulator = BucketAccumulator(effectiveDurationMs, coarseBucketMs)
                        val coarseResult = frameSource.decodeCoarse(
                            request = effectiveRequest,
                            anchorCount = DEFAULT_COARSE_ANCHORS,
                            onChunk = coarseAccumulator::consumeChunk
                        )
                        if (coarseResult.durationMs > 0L) {
                            effectiveDurationMs = coarseResult.durationMs
                            effectiveRequest = effectiveRequest.copy(durationMs = effectiveDurationMs)
                        }
                        if (effectiveDurationMs <= 0L) {
                            send(AudioProfileState.Unavailable(request.songId))
                            return@withContext
                        }
                        if (coarseResult.seekable && coarseAccumulator.totalSamples > 0L) {
                            isSeekableFast = coarseResult.isSeekableFast
                            val extracted = coarseAccumulator.buildResult(
                                detectionMode = request.detectionMode,
                                isRefined = false,
                                interpolateUnobserved = true
                            )
                            cacheStore.write(
                                request = effectiveRequest,
                                profile = extracted.profile,
                                highlights = extracted.highlights,
                                isSeekableFast = isSeekableFast
                            )
                            coarseEmitted = true
                            send(
                                AudioProfileState.Ready(
                                    songId = request.songId,
                                    profile = extracted.profile,
                                    highlights = extracted.highlights,
                                    isRefining = true
                                )
                            )
                        }
                    }
                }

                val stage2DurationMs = effectiveDurationMs
                if (stage2DurationMs <= 0L) {
                    if (!coarseEmitted) {
                        send(AudioProfileState.Unavailable(request.songId))
                    }
                    return@withContext
                }
                val bucketDurationMs = AcousticFeatureExtractor.bucketDurationFor(stage2DurationMs)
                val refinedAccumulator = BucketAccumulator(stage2DurationMs, bucketDurationMs)
                val usedStridedStage2 = isSeekableFast && stage2DurationMs > AcousticFeatureExtractor.TWO_HOURS_MS
                var lastProgressUpdate = 0f

                val refinedResult = frameSource.decodeRefined(
                    request = effectiveRequest,
                    isSeekableFast = isSeekableFast,
                    bucketDurationMs = bucketDurationMs,
                    onChunk = refinedAccumulator::consumeChunk,
                    onProgressFraction = { fraction ->
                        if (!coarseEmitted &&
                            effectiveDurationMs >= COARSE_STAGE_THRESHOLD_MS &&
                            refinedAccumulator.totalSamples > 0L &&
                            fraction in 0.24f..0.95f &&
                            fraction - lastProgressUpdate >= STREAMING_PROGRESS_STEP
                        ) {
                            lastProgressUpdate = fraction
                            val snapshot = refinedAccumulator.buildResult(
                                detectionMode = request.detectionMode,
                                isRefined = false,
                                interpolateUnobserved = false
                            )
                            trySend(
                                AudioProfileState.Ready(
                                    songId = request.songId,
                                    profile = snapshot.profile,
                                    highlights = snapshot.highlights,
                                    isRefining = true
                                )
                            )
                        }
                    }
                )

                val finalDurationMs = if (refinedResult.durationMs > 0L) {
                    refinedResult.durationMs
                } else {
                    effectiveDurationMs
                }

                if (!refinedResult.completed || finalDurationMs <= 0L || refinedAccumulator.totalSamples == 0L) {
                    if (!coarseEmitted) {
                        send(AudioProfileState.Unavailable(request.songId))
                    }
                    return@withContext
                }

                val finalExtracted = refinedAccumulator.buildResult(
                    detectionMode = request.detectionMode,
                    isRefined = true,
                    interpolateUnobserved = usedStridedStage2
                )
                cacheStore.write(
                    request = effectiveRequest,
                    profile = finalExtracted.profile,
                    highlights = finalExtracted.highlights,
                    isSeekableFast = isSeekableFast
                )
                send(
                    AudioProfileState.Ready(
                        songId = request.songId,
                        profile = finalExtracted.profile,
                        highlights = finalExtracted.highlights,
                        isRefining = false
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                send(AudioProfileState.Unavailable(request.songId))
            } finally {
                Thread.currentThread().priority = previousThreadPriority
            }
        }
    }

    suspend fun clearCache() {
        cacheStore.clearCache()
    }

    companion object {
        const val COARSE_STAGE_THRESHOLD_MS = 5 * 60_000L
        const val DEFAULT_COARSE_ANCHORS = 120
        private const val STREAMING_PROGRESS_STEP = 0.25f
    }
}
