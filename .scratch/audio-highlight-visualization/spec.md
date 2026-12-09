Status: ready-for-agent

# Audio Highlight Visualization Specification

## Problem Statement

Listeners playing 4–5+ hour ASMR recordings (such as 1.5–4.0 GB stereo lossless FLAC streams) cannot easily locate sustained high-interest segments on a conventional linear progress slider. On a mobile portrait screen, 5 hours compresses to roughly 45–60 seconds per display pixel, making precision scrubbing tedious, while naive volume-only peak indicators are easily misled by loud center-panned chatting, coughs, or microphone bumps rather than genuine sustained binaural triggers.

## Solution

Provide an acoustic **Energy Profile** waveform seekbar across all seven Now Playing styles—visually inspired by a clean, symmetric vertical-bar contour—paired with automatic **Highlight Segment** detection, compact jump navigation (`◀ i/N ▶`) with a **Lead-in** buffer, and an on-demand full-width floating **Zoom Strip** for second-level scrubbing. Audio analysis runs asynchronously without blocking playback via two-stage progressive decoding and persists results per file fingerprint outside the main app database.

## User Stories

1. As a listener, I want the Now Playing seekbar to display a symmetric vertical-bar **Energy Profile** of the active track, so that I can visually read loudness shifts at a glance.
2. As a listener, I want to switch the seekbar style among Standard, Squiggly, and Waveform in Now Playing settings, so that I keep full control over playback appearance.
3. As an existing user who previously enabled the squiggly seekbar toggle, I want my preference migrated automatically into the new 3-way seekbar style selector without losing my setting.
4. As a listener playing a 3–5 minute song with Waveform style enabled, I want to see the track's **Energy Profile** without distracting highlight jump controls, so that short music playback stays clean.
5. As a listener playing **Long-Form Audio** (duration at or above the configurable threshold, defaulting to 15 minutes), I want the player to automatically highlight **Highlight Segments** and enable highlight navigation, so that long recordings unlock precision tools automatically.
6. As a listener, I want to configure the **Long-Form Audio** duration threshold (e.g., 5, 15, or 30 minutes) in Now Playing settings, so that I can match the threshold to my library.
7. As an ASMR listener, I want the default **ASMR Binaural** detection mode to score sustained stereo asymmetry and high-frequency texture alongside loudness, so that genuine ear-to-ear triggers stand out over loud center-panned talking.
8. As a podcast or audiobook listener, I want an optional **General Loudness** detection mode, so that non-binaural **Long-Form Audio** tracks highlight sustained vocal energy purely by loudness.
9. As a listener playing a mono recording while **ASMR Binaural** mode is active, I want detection to degrade gracefully to loudness plus high-frequency activity, so that mono recordings still produce meaningful **Highlight Segments**.
10. As an ASMR listener, I want brief loud noises under 30 seconds (such as coughs or mic bumps, i.e., **Transient Spikes**) to be suppressed from **Highlight Segments**, so that accidental noises never masquerade as highlights.
11. As an ASMR listener, I want adjacent high-energy triggers separated by brief pauses (up to 25 seconds) to merge into a single **Highlight Segment**, so that one continuous performance is not fragmented into tiny jumps.
12. As a listener playing a flat or uniformly loud recording with insufficient contrast above its **Baseline Energy**, I want the player to omit **Highlight Segments** rather than fabricating fake ones, so that highlights remain trustworthy.
13. As a listener opening an uncached 4 GB multi-hour FLAC, I want audio playback to start immediately with a playable placeholder waveform before analysis completes, so that analysis never delays listening.
14. As a listener opening a large seekable recording for the first time, I want a fast Stage 1 coarse **Energy Profile** and preliminary **Highlight Segments** within a few seconds, followed silently by a Stage 2 dense refinement, so that I can jump to highlights almost immediately.
15. As a listener playing an audio format whose container does not support reliable random seeking, I want analysis to fall back seamlessly to single-stage left-to-right streaming decode with progressive updates, so that every playable format is supported.
16. As a returning listener reopening a previously analyzed recording, I want the cached **Energy Profile** and **Highlight Segments** to load nearly instantaneously from local storage, so that the device avoids redundant decoding work.
17. As a user who replaces a file on disk or switches detection mode, I want stale cache entries to invalidate automatically via file fingerprint and algorithm metadata, so that displayed highlights always match the active audio and mode.
18. As a user concerned about storage and cloud backup quotas, I want **Energy Profile** caches stored outside the Room database under a 50 MB LRU cap with a settings button to clear them, so that cloud backups and storage stay lean.
19. As a listener using any of the seven Now Playing skins (portrait or landscape) or any color mode (App Theme, Simple, Vibrant, Material You, Blur), I want the waveform and **Highlight Segments** to adapt smoothly with accessible color contrast, so that the UI always looks native and legible.
20. As a listener viewing **Long-Form Audio**, I want **Highlight Segments** visually distinguished in high-contrast accent color while unplayed and played normal regions preserve a subtle foreground hierarchy, so that highlights pop unmistakably.
21. As a listener, I want a compact `◀ i/N ▶` jump capsule directly under the waveform that seeks to `max(0, startMs - 3000)` (a 3-second **Lead-in**), so that jumping into a highlight starts right before the trigger begins.
22. As a listener dragging across the main waveform, I want a live tooltip showing `H:MM:SS` and active segment label (e.g. `2:14:35 · 高能 #3`) plus a subtle haptic tick when crossing into a **Highlight Segment**, without forced magnetic snapping, so that scrubbing feels informative and exact.
23. As a listener wanting second-level precision on a 5-hour recording, I want to open a full-width floating **Zoom Strip** above the seekbar (via long-press/upward drag, zoom button, or tapping `i/N`) with selectable `2m`, `10m`, and `30m` spans, so that inline-timestamp skins never restrict fine scrubbing width.
24. As a listener using the MiniPlayer, I want it to keep a clean standard linear bar when Waveform style is chosen (rather than crowding a tiny bar with waveform strokes), so that the MiniPlayer stays legible.

## Implementation Decisions

- **Domain Terminology & ADRs**: All modules, preferences, and user-facing strings use the vocabulary in `GLOSSARY.md` (**Energy Profile**, **Highlight Segment**, **Long-Form Audio**, **Transient Spike**, **Baseline Energy**, **Zoom Strip**, **Lead-in**) and follow `ADR-0001` (separate `noBackupFilesDir` cache), `ADR-0002` (two-stage progressive decoding with streaming fallback), and `ADR-0003` (Custom `View` in `MusicSlider` + floating overlay **Zoom Strip**).
- **Shared Timeline & Domain Models (`HighlightTimelineController`, `AudioProfileState`)**:
  - Core types: `SeekBarStyle` (`Standard`, `Squiggly`, `Waveform`), `HighlightDetectionMode` (`AsmrBinaural`, `GeneralLoudness`), `EnergyProfile`, `HighlightSegment`, and `AudioProfileState` (`Idle`, `Loading`, `Ready`, `Unavailable`):
    ```kotlin
    sealed interface AudioProfileState {
        data object Idle : AudioProfileState
        data class Loading(val songId: Long) : AudioProfileState
        data class Ready(
            val songId: Long,
            val profile: EnergyProfile,
            val highlights: List<HighlightSegment>,
            val isRefining: Boolean
        ) : AudioProfileState
        data class Unavailable(val songId: Long) : AudioProfileState
    }
    ```
  - All duration and seek calculations operate in `Long` milliseconds (`Double` fraction math) so multi-hour tracks (`> 28,800,000 ms`) never suffer integer overflow or precision drift.
  - `HighlightTimelineController` enforces the **Long-Form Audio** threshold (`default 15m`), computes resampled bar arrays and highlight masks, resolves prev/next **Highlight Segment** targets with 3s **Lead-in** (`max(0L, startMs - 3_000L)`; tapping prev while >2s inside a segment rewinds to that segment's **Lead-in**, otherwise jumps to the prior segment), builds scrub tooltip/haptic boundary transitions, and clamps **Zoom Strip** windows (`2m`, `10m`, `30m`) inside `[0L, durationMs]`.
- **Two-Stage Acoustic Engine & Fingerprint Cache (`AudioProfileRepository`, `AudioFrameSource`, `AudioProfileCacheStore`)**:
  - `AudioFrameSource` abstracts decoded PCM feeding (supporting 16-bit, 24-bit packed, 32-bit int, and 32-bit float encodings) with `MediaCodec` + `MediaExtractor` as the Android adapter.
  - Stage 1 performs ~120 seek-sampled anchors across long tracks to emit a coarse `Ready(..., isRefining = true)` state in ~1–3s; if monotonic seeking fails, it transparently falls back to single-stage streaming decode. Stage 2 runs at background single-concurrency priority with cooperative coroutine cancellation on track changes.
  - Acoustic scoring computes broadband RMS (Visual **Energy Profile**) alongside stereo asymmetry (`|L - R|` & side-to-mid ratio) and first-order high-frequency energy for **ASMR Binaural** **Highlight Segment** detection.
  - Segmentation drops brief micro-spikes before merging adjacent intervals separated by `<= 25_000 ms`, enforces minimum **Highlight Segment** duration `>= 30_000 ms`, and suppresses highlights altogether when track contrast above **Baseline Energy** falls below a minimum floor.
  - `AudioProfileCacheStore` persists compact binary profiles under `noBackupFilesDir/audio_profiles/` keyed by SHA-256 fingerprint (`source + fileSize + lastModified + algorithmVersion + detectionMode`), resumes incomplete `coarse` caches on reopen, enforces a 50 MB LRU cap, and exposes cache clearing.
- **Custom View Seekbar, Compact Nav Row & Floating Overlay (`MusicSlider`, `WaveformSeekBarView`, `WaveformZoomPopup`)**:
  - `MusicSlider` switches cleanly across `Standard`, `Squiggly`, and `Waveform` styles while preserving backward-compatible `Int` listener callbacks and adding `Long` millisecond callbacks for multi-hour precision.
  - `WaveformSeekBarView` draws symmetric vertical rounded bars, displays an animated/subtle dot placeholder while `Idle`/`Loading`, requests parent touch interception lock on `ACTION_DOWN` so BottomSheet/ViewPager gestures do not hijack horizontal or upward drags, shows an unclipped scrub tooltip pill, triggers clock-tick haptic feedback on entering/leaving a **Highlight Segment**, and transitions seamlessly into the **Zoom Strip** on upward drag or long-press.
  - A compact `24dp` navigation row inside the waveform container shows `◀ i/N ▶` + a zoom button only when `isLongFormAudio && highlights.isNotEmpty()`, staying `GONE` otherwise.
  - `WaveformZoomPopup` anchors as a full-screen-width `PopupWindow` directly above `MusicSlider` with `2m`/`10m`/`30m` span toggles, active segment info, prev/next buttons, and high-resolution local bar scrubbing.
  - Tint animation helpers support the waveform container natively so all seven Now Playing skins transition cover-derived color schemes smoothly without falling back to `backgroundTintList`.
- **Preferences & Player Integration (`PlayerViewModel`, `AbsPlayerControlsFragment`, `Preferences`)**:
  - Migrate legacy `squiggly_seek_bar` seamlessly into `seek_bar_style` (`Standard` / `Squiggly` / `Waveform`), keep `MiniPlayerFragment` linear when `Waveform` is active, and expose style, threshold, detection mode, and clear-cache actions in Now Playing preferences.
  - `PlayerViewModel` observes active song + preferences via `flatMapLatest` so switching tracks cancels stale decoding immediately and non-`Waveform` styles incur zero decode overhead.

## Testing Decisions

- **Testing Philosophy**: Tests exercise public module interfaces using deterministic inputs and real filesystem temp directories, verifying observable outputs and invariants rather than internal helpers or mocked collaborators.
- **Seam 1 (`AudioProfileRepository`)**: Behavioral JUnit tests fed by an in-memory `AudioFrameSource` adapter and temp directory cache covering: Stage 1 → Stage 2 progression, non-seekable streaming fallback, fingerprint cache hit/miss/coarse-resume/50 MB LRU eviction/`clearCache()`, **ASMR Binaural** preference for stereo HF triggers over loud center-panned speech, **Transient Spike** rejection (`< 30s`), `<= 25s` gap merging, flat-track empty highlight guard, and 16/24/32/float PCM encoding equivalence.
- **Seam 2 (`HighlightTimelineController`)**: Behavioral JUnit tests covering **Long-Form Audio** threshold gating, 8-hour `Long` precision, 3s **Lead-in** clamping & prev/next highlight cursor rules, scrub tooltip & boundary-crossing haptic triggers, **Zoom Strip** window clamping across `2m/10m/30m`, and legacy `squiggly_seek_bar` preference migration.
- **Prior Art**: Follows the existing fast JUnit 4 behavioral test style in `StoragePathsTest` and `LrcLyricsParserTest`.
- **Calibration & Device Verification**: Offline acoustic calibration against real 4–8 hour 24-bit 48kHz 3DIO FLAC samples, followed by full APK verification on Pixel 7a (`3A261JEHN04724`) validating non-blocking playback, Stage 1/2 latency & memory, cache reuse, 3s **Lead-in** jumps, **Zoom Strip** scrubbing, and visual checks across multiple Now Playing skins.

## Out of Scope

- Modifying Now Playing playback transport buttons (skip intervals, speed controls, favorite/like buttons).
- Manual user bookmark creation, highlight editing, or manual annotation persistence (cache format reserves future extensibility only).
- Waveform rendering inside `MiniPlayerFragment`, home widgets, or notification media controls.
- Background whole-library pre-scanning when tracks are not currently opened in the player.

## Further Notes

- Real ASMR sample analysis on the target corpus confirmed **48 kHz, 2-channel, 24-bit lossless FLAC** streams ranging from **1.5 GB to 4.03 GB** (**4.4 h to 7.8 h**), making 24-bit packed PCM decoding and seek-sampled Stage 1 startup mandatory requirements rather than edge cases.
