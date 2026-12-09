# 01: Preferences, Domain Models & Highlight Timeline Controller

**What to build:** Deliver the shared domain types (`SeekBarStyle`, `HighlightDetectionMode`, `EnergyProfile`, `HighlightSegment`, `AudioProfileState`), the pure-Kotlin `HighlightTimelineController` seam handling **Long-Form Audio** gating, 3-second **Lead-in** highlight jumps, scrub tooltips/haptics, and **Zoom Strip** window geometry, plus the Now Playing preference extensions (`seek_bar_style` with automatic migration from legacy `squiggly_seek_bar`, **Long-Form Audio** threshold, detection mode, and clear-cache entry) and MiniPlayer compatibility.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

## Acceptance Criteria

- [ ] `SeekBarStyle`, `HighlightDetectionMode`, `EnergyProfile` (with window bar resampling), `HighlightSegment`, and `AudioProfileState` exist and compile cleanly.
- [ ] `HighlightTimelineController` implements and passes TDD behavioral unit tests covering: 15m default **Long-Form Audio** gating, 8-hour (`28,800,000 ms`) `Long` precision, 3s **Lead-in** jump calculation & prev/next rules, scrub tooltip formatting (`H:MM:SS · 高能 #N`) + boundary haptic trigger detection, and `2m / 10m / 30m` **Zoom Strip** window clamping/mapping.
- [ ] Legacy `squiggly_seek_bar` preference migrates seamlessly into `seek_bar_style`, while MiniPlayer remains a clean linear bar whenever `Waveform` is active.
- [ ] Now Playing preference XML and localized strings expose seekbar style, **Long-Form Audio** threshold, detection mode, and clear-cache preference items.
- [ ] `./gradlew testGithubDebugUnitTest` passes completely.
