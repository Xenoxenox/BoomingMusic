# 03: Custom View Waveform Seekbar, Compact Nav Row & Floating Zoom Strip

**What to build:** Deliver the custom Android `View` rendering layer inside `MusicSlider`: `WaveformSeekBarView` (symmetric rounded vertical bars, two-layer contrast coloring for normal vs **Highlight Segment** bars, placeholder pulse state, touch-intercept lock, unclipped scrub tooltip pill, boundary-crossing haptic feedback, upward-drag/long-press **Zoom Strip** trigger), the compact `24dp` `◀ i/N ▶` + zoom row (`GONE` when not **Long-Form Audio** or empty highlights), the full-width floating `WaveformZoomPopup` (`2m / 10m / 30m` spans + high-res local scrubbing + quick prev/next highlight buttons), `Long`-safe `MusicSlider` listeners, and smooth `ViewExt` color tint animation across all 7 Now Playing skins.

**Blocked by:** 01: Preferences, Domain Models & Highlight Timeline Controller

**Status:** ready-for-agent

## Acceptance Criteria

- [ ] `MusicSlider` supports switching among `Standard`, `Squiggly`, and `Waveform` styles at runtime while keeping existing `Slider`/`SeekBar` listeners functional and adding `Long` millisecond seek/preview callbacks.
- [ ] `WaveformSeekBarView` renders symmetric bars with high-contrast **Highlight Segment** accents derived from `PlayerColorScheme` (with single-color tint fallback), shows an immediate scrubbable placeholder before Stage 1 completes, and locks parent touch interception during drags.
- [ ] Compact navigation capsule (`◀ i/N ▶` + zoom button) hides automatically on short tracks or tracks with zero **Highlight Segments**.
- [ ] Floating `WaveformZoomPopup` displays full-screen-width directly above `MusicSlider` across inline-timestamp and below-timestamp skins without layout shifts, supporting `2m / 10m / 30m` span switching and second-level scrubbing.
- [ ] `View.animateTintColor` natively tints the waveform container instead of falling back to `backgroundTintList`.
- [ ] `./gradlew testGithubDebugUnitTest :app:compileGithubDebugKotlin` passes cleanly.
