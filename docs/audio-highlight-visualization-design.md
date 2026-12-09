# Audio Highlight Visualization — Design Decisions

Shared specification settled via design review for BoomingMusic's long-form audio (4–5 h ASMR recordings) Energy Profile & Highlight Segment visualization UI.

> Domain terminology is maintained in [GLOSSARY.md](../GLOSSARY.md).
> Architectural trade-offs are recorded in [docs/adr/](./adr/).

---

## 1. Scope & Applicability

- **In Scope**: Symmetric vertical-bar waveform seekbar (inspired by reference UI), automatic acoustic Energy Profile extraction, Highlight Segment detection, prev/next highlight jump navigation, on-demand full-width Zoom Strip for second-level scrubbing, local persistent caching, and settings integration.
- **Out of Scope (Phase 1)**:
  - Modifying Now Playing transport controls (skip ±N s, speed, like/bookmark buttons).
  - Manual user bookmarks / highlight editing (cache and model schema leave extension points for future manual markers).
  - MiniPlayer waveform rendering (falls back to standard linear progress bar).
- **Triggering Policy**:
  - **Seekbar Style**: Upgrade existing `squiggly_seek_bar` preference to a 3-way style selector (`Standard` / `Squiggly` / `Waveform`), with automatic migration for existing users. Applies across all 7 Now Playing styles via `MusicSlider`.
  - **Long-Form Audio Enhancement**: All tracks render the Energy Profile waveform when `Waveform` style is active; Highlight Segment highlighting, jump navigation, and Zoom Strip activate automatically for **Long-Form Audio** (default duration threshold **≥ 15 minutes**, user-configurable e.g. 5 / 15 / 30 min).

---

## 2. Acoustic Analysis & Highlight Detection

### 2.1 Dual-Layer Feature Model
- **Energy Profile (Visual Bar Heights)**: Reflects broadband loudness envelope (RMS) so bar heights faithfully represent perceived volume across the track.
- **Highlight Segment Scoring**:
  - Supports two selectable detection profiles (default: **ASMR Binaural**):
    1. **ASMR Binaural (Default)**: Combines sustained RMS loudness + binaural channel asymmetry (`|L - R|` energy, capturing close-mic 3DIO/KU100 triggers while suppressing center-panned chatting) + high-frequency activity (first-order high-pass/difference energy for ear-licking, breathing, water sounds). Automatically degrades to loudness + high-frequency for mono sources.
    2. **General Loudness**: Sustained broadband RMS elevation only.

### 2.2 Segmentation Rules (Defaults, Calibrated Against Real Samples)
- **Transient Spike Suppression**: Minimum highlight duration **≥ 30 s** to filter coughs, mic bumps, and short bursts.
- **Gap Merging**: Adjacent highlight intervals separated by **≤ 25 s** merge into a single continuous Highlight Segment.
- **Baseline & Flat-Track Guard**: Adaptive thresholding relative to the track's **Baseline Energy** (median / robust dispersion) with a minimum contrast floor; flat or uniformly loud tracks degrade cleanly to a plain Energy Profile without fabricating false highlights.

### 2.3 Two-Stage Progressive Decoding (ADR-0002)
- **Zero Playback Blocking**: Playback begins immediately while analysis runs asynchronously off the main thread; track switches cancel in-flight analysis via structured concurrency.
- **Stage 1 (Coarse, ~1–3 s target)**: Fast container seek-sampling builds the initial full-track Energy Profile and preliminary Highlight Segments.
- **Stage 2 (Refined, Background)**: Low-priority dense/full decoding generates high-resolution profile data (for Zoom Strip) and finalized Highlight Segment boundaries, silently refreshing UI and persisting to cache.
- **Fallback**: Formats without reliable random seek automatically run single-stage left-to-right streaming decode with progressive UI updates.

---

## 3. UI & Interaction Design

### 3.1 Main Waveform Seekbar (`MusicSlider`, ADR-0003)
- **Visual Style**: Symmetric rounded vertical bars (~56–68 bars across width), matching the clean aesthetic of the reference screenshot.
- **Two-Layer Color Semantics** (auto-adapts to all 7 skin dynamic color schemes with contrast safeguards):
  - **Normal Regions**: Played foreground at high opacity; unplayed foreground at low semi-transparent opacity.
  - **Highlight Segments**: High-contrast theme accent color (prominent while unplayed; distinct and readable once played).
- **Scrubbing Feedback**: Dragging displays an anchored tooltip above the thumb showing exact timestamp (`H:MM:SS`) and current Highlight Segment label when inside one (e.g., `2:14:35 · 高能 #3`). Light haptic tick on crossing a highlight boundary; no forced magnetic snapping.

### 3.2 Compact Highlight Navigation Row
- Hosted inside `MusicSlider` directly beneath the waveform bars (`~24 dp` height); `GONE` when the track is not Long-Form Audio or has no Highlight Segments.
- Contains lightweight prev/next highlight jump capsule (`◀ 3/8 ▶`) and a Zoom Strip trigger icon.
- **Jump Lead-in**: Jumping to a Highlight Segment seeks to `max(0, startMs - 3_000)` (3-second lead-in).

### 3.3 Floating Zoom Strip Overlay
- Anchored directly above `MusicSlider` as a **full-screen-width floating overlay** (avoids layout reflow and bypasses 56 dp side guidelines in inline-timestamp themes).
- Triggered on demand (long-press / upward drag while scrubbing, tapping the Zoom icon, or tapping the `3/8` capsule).
- Displays a high-resolution waveform window centered on the active position (default ±5 min, switchable spans e.g. `2m` / `10m` / `30m`) with smooth second-level scrubbing; dismisses on release or outside tap.

---

## 4. Caching & Persistence (ADR-0001)

- **Location**: `context.noBackupFilesDir/audio_profiles/` (excluded from Android Auto Backup and `.bmgbak`).
- **Cache Key / File Fingerprint**: `source identifier (URI/path) + fileSize + lastModified + algorithmVersion + detectionProfile`.
- **Eviction & Maintenance**: 50 MB LRU cap (~700+ five-hour profiles at ~40–70 KB each) plus a user-accessible "Clear waveform cache" option in settings.

---

## 5. Calibration & Real-Device Verification Plan

1. **Offline Calibration on Real Samples**: Run the shared Kotlin/JVM analyzer on 2–3 representative 4–5 hour 3DIO/KU100 FLAC recordings from `G:\Download\audio\suzu\filester\` to validate Highlight Segment distribution, false-positive suppression (chatting/coughs), and runtime baseline.
2. **Pixel 7a End-to-End Verification (`3A261JEHN04724`)**:
   - Push 1 real 4–5 hour FLAC + 1 standard short track to `/sdcard/Music/` via `adb`.
   - Build and install `./gradlew :app:assembleGithubDebug`.
   - Verify: instant playback without stutter, Stage 1 latency, Stage 2 refinement & memory stability, instant cache hit on reopen, light/dark themes across Now Playing skins, highlight jump with 3 s lead-in, and Zoom Strip fine scrubbing.
