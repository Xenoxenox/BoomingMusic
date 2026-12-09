# 02: Two-Stage Acoustic Analyzer, MediaCodec Adapter & Binary Cache

**What to build:** Deliver `AudioProfileRepository` (Seam 1), the injectable `AudioFrameSource` interface + Android `MediaCodec`/`MediaExtractor` 2-stage progressive decoder (with non-seekable streaming fallback and full 16/24-bit packed/32-bit/float PCM support), the dual-layer acoustic feature extractor (**Energy Profile** RMS + **ASMR Binaural** stereo `|L-R|` & high-frequency activity + **General Loudness** fallback), **Highlight Segment** detector (**Transient Spike** suppression `< 30s`, `<= 25s` gap merging, **Baseline Energy** flat-track guard), and `AudioProfileCacheStore` under `noBackupFilesDir/audio_profiles/` with 50 MB LRU eviction.

**Blocked by:** 01: Preferences, Domain Models & Highlight Timeline Controller

**Status:** ready-for-agent

## Acceptance Criteria

- [ ] `AudioFrameSource` supports streaming and seek-sampled decoding across 16-bit, 24-bit packed, 32-bit int, and 32-bit float PCM buffers without per-frame heap array churn.
- [ ] `AudioProfileRepository` passes TDD behavioral unit tests (via in-memory `AudioFrameSource` + temp filesystem cache) covering: Stage 1 coarse → Stage 2 refined progression, automatic streaming fallback, cache hit/invalidation/coarse-resume/50 MB LRU/`clearCache()`, stereo binaural trigger preference over loud center-panned talking, `< 30s` **Transient Spike** rejection, `<= 25s` gap merging, flat-track empty highlights, and 16/24/32/float PCM equivalence.
- [ ] `MediaCodecAudioFrameSource` safely opens/closes file descriptors, verifies monotonic seek progression before trusting seek sampling, and respects cooperative coroutine cancellation.
- [ ] `./gradlew testGithubDebugUnitTest` passes completely.
