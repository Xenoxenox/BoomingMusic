# 04: Player ViewModel/Controls Wiring, DI & Real Sample Calibration

**What to build:** Wire `AudioFrameSource`, `AudioProfileCacheStore`, and `AudioProfileRepository` into Koin DI, connect `PlayerViewModel` (`audioProfileStateFlow` driven via `flatMapLatest` over active track and preferences with zero decode overhead when Waveform style is inactive), connect `AbsPlayerControlsFragment` (seekbar style, color scheme, `HighlightTimelineController`, 3s **Lead-in** highlight jumps, **Zoom Strip** seeking, live preference updates) and `NowPlayingPreferencesFragment` (clear cache action), and run offline acoustic calibration on 2–3 real 4–5+ hour 24-bit 48kHz 3DIO FLAC samples from `G:\Download\audio\suzu\filester\` to tune and lock down segmentation thresholds.

**Blocked by:** 02: Two-Stage Acoustic Analyzer, MediaCodec Adapter & Binary Cache; 03: Custom View Waveform Seekbar, Compact Nav Row & Floating Zoom Strip

**Status:** ready-for-agent

## Acceptance Criteria

- [ ] Koin DI resolves all audio profile components cleanly without runtime cycles or missing bindings.
- [ ] `PlayerViewModel` cancels in-flight analysis immediately on song switch and emits `Idle` when seekbar style is not `Waveform`.
- [ ] All 7 Now Playing styles receive live **Energy Profile**, **Highlight Segment**, color scheme, and preference updates through `AbsPlayerControlsFragment`, with exact `Long` ms seeking and 3s **Lead-in** highlight jumps.
- [ ] Offline calibration results on real `filester` 4–5+ hour FLACs confirm sensible **Highlight Segment** counts/durations, **Transient Spike** suppression, and lower scores on center-panned talking; tuned parameters and regression tests are committed, and temporary calibration PCM artifacts are cleaned up.
- [ ] `./gradlew testGithubDebugUnitTest :app:assembleGithubDebug` passes cleanly.
