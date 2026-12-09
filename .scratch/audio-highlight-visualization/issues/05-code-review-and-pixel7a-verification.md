# 05: Two-Axis Code Review & Rooted Pixel 7a End-to-End Verification

**What to build:** Perform the two-axis code review (Standards + Spec) against `master...HEAD`, resolve any findings, run full unit tests and APK build, and verify end-to-end on the connected Pixel 7a (`3A261JEHN04724`) using a real multi-GB 4–5h 24-bit 48kHz 3DIO FLAC plus a short track (< 5m): non-blocking instant playback, Stage 1 & Stage 2 latency and heap stability, persistent `noBackupFilesDir/audio_profiles/` binary cache reuse, short-track suppression of highlight nav, 3s **Lead-in** highlight jumping, **Zoom Strip** (`2m / 10m / 30m`) scrubbing, and visual screenshot inspection across multiple Now Playing skins.

**Blocked by:** 04: Player ViewModel/Controls Wiring, DI & Real Sample Calibration

**Status:** ready-for-agent

## Acceptance Criteria

- [ ] Two-axis code review (Standards + Spec) completed and all actionable findings fixed.
- [ ] `./gradlew testGithubDebugUnitTest :app:assembleGithubDebug` exits 0 with all unit tests passing.
- [ ] Pixel 7a real-device test passes with real multi-hour FLAC + short track: instant playback, Stage 1/2 completion without OOM, verified compact cache file & reopen cache hit, verified 3s **Lead-in** seek via `media_session`, and visually inspected screenshots of main waveform + **Zoom Strip** across >= 2 Now Playing skins.
- [ ] Temporary worktrees removed and all spec/issue files updated to `Status: resolved`.
