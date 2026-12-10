Status: ready-for-agent

# Waveform Gesture Simplification Specification

## Problem Statement

While the **Energy Profile** waveform seekbar and **Highlight Segment** highlighting solve the visibility problem on 4–5+ hour ASMR recordings, the current Now Playing chrome introduces unnecessary visual and interactive clutter:

1. A persistent secondary navigation row (`◀ i/N ▶` highlight jump capsule plus a standalone `🔍` zoom button) sits beneath the main waveform bars, increasing the vertical footprint of the seekbar area and competing with the clean, single-row aesthetic of the reference design across BoomingMusic's seven Now Playing styles.
2. Users already spot high-energy regions visually from the highlighted waveform bars and drag directly toward them; having separate jump buttons both under the main waveform and inside the **Zoom Strip** overlay duplicates navigation paths and forces users to manage a sticky popup card (`×` close button and clickable span chips) after scrubbing.
3. Stationary long-press triggering on the main waveform can accidentally pop up the **Zoom Strip** while a user simply pauses to read a scrub timestamp, and the gesture currently fires even on short music tracks below the **Long-Form Audio** threshold.

## Solution

Simplify the Waveform seekbar experience by removing all persistent highlight-jump and zoom-trigger buttons (`◀ i/N ▶`, `🔍`, and the inner **Zoom Strip** jump/close/span buttons), returning the main seekbar to a clean single-row **Energy Profile** waveform across all seven Now Playing styles. Keep visual **Highlight Segment** emphasis, minimal scrub timestamps (`H:MM:SS` or `H:MM:SS · 高能 #N`), and boundary haptic ticks on the main waveform, while evolving the **Zoom Strip** into a pure, transient, upward-drag fine-scrubbing gesture gated strictly to **Long-Form Audio** with two-tier vertical precision (`10m ↔ 2m`) and automatic dismissal on finger release.

## User Stories

1. As a listener using the Waveform seekbar style, I want the Now Playing seekbar to display only the single-row symmetric vertical-bar **Energy Profile** with no secondary button row beneath it, so that the player stays visually clean and faithful to the reference aesthetic across all seven Now Playing styles.
2. As a listener using inline-timestamp Now Playing themes, I want the waveform seekbar to sit at a compact single-row height without extra vertical chrome underneath, so that timestamps and surrounding transport controls stay balanced and unobstructed.
3. As a listener playing **Long-Form Audio** (duration at or above the configured threshold, defaulting to 15 minutes), I want **Highlight Segments** to remain visually distinguished on the waveform with high-contrast theme colors, so that I can spot sustained high-energy sections at a glance without needing jump buttons.
4. As a listener playing a short track (duration below the **Long-Form Audio** threshold), I want the waveform to render only the plain **Energy Profile** without highlight coloring, highlight tooltip labels, or zoom gestures, so that short songs stay distraction-free.
5. As a listener dragging across the main waveform on **Long-Form Audio**, I want a minimal floating tooltip showing only the exact timestamp (`H:MM:SS`) or timestamp with segment label (`H:MM:SS · 高能 #N`) when inside a **Highlight Segment**, with no instructional hint text, so that feedback stays concise and uncluttered.
6. As a listener dragging across a **Highlight Segment** boundary on **Long-Form Audio**, I want a light haptic tick (`CLOCK_TICK`) when entering or switching between **Highlight Segments**, so that I can feel segment boundaries even without looking closely.
7. As a listener holding my finger stationary on the main waveform to inspect a timestamp, I want the player never to pop up the **Zoom Strip** from a stationary long press, so that reading timestamps never causes accidental zoom popups.
8. As a listener scrubbing **Long-Form Audio**, I want dragging my finger upward past a clear vertical threshold (`≥ 36 dp`) to seamlessly open the full-width floating **Zoom Strip** centered on my current scrub position, so that I can transition directly from coarse positioning to precision scrubbing in one continuous motion.
9. As a listener scrubbing a short track below the **Long-Form Audio** threshold, I want upward dragging on the waveform never to open the **Zoom Strip**, so that multi-tier precision scrubbing stays strictly scoped to **Long-Form Audio**.
10. As a listener entering the **Zoom Strip** via upward drag, I want the initial zoom tier to cover a `10m` window centered on my current scrub position, so that I can quickly locate the start or end of a **Highlight Segment** on a 4–5 hour recording.
11. As a listener who wants second-level precision inside the **Zoom Strip**, I want continuing to drag upward past a second vertical threshold (`≥ 96 dp`) to smoothly switch from the `10m` window to a `2m` window, so that I can pinpoint an exact second without lifting my finger.
12. As a listener switching between the `10m` and `2m` precision tiers by dragging vertically, I want the **Zoom Strip** to re-anchor smoothly at my current scrub timestamp without jumping backward or forward, and to give a light haptic confirmation while highlighting the active tier indicator, so that tier transitions feel rock-solid and predictable.
13. As a listener in the `2m` precision tier who wants a slightly wider local view again, I want dragging my finger back down past a hysteresis threshold (e.g., `< 76 dp`) to smoothly return to the `10m` tier without chattering around the boundary, so that I can fluidly widen and tighten precision during a single gesture.
14. As a listener inside the **Zoom Strip**, I want the floating card to display only read-only context—current timestamp, active **Highlight Segment** range (or window range), read-only `10m` / `2m` precision indicator, high-resolution local waveform with playhead, and window start/end timestamps—with no `×` close button, clickable span chips, or `◀ ▶` jump buttons, so that the overlay is minimal and purpose-built for single-finger touch scrubbing.
15. As a listener who has entered the **Zoom Strip** and subsequently moves my finger down toward the main waveform height, I want the interaction to stay locked in **Zoom Strip** mode (only adjusting precision between `2m` and `10m`) until I release my finger, so that downward drift never causes an accidental coarse-scrub jump.
16. As a listener scrubbing horizontally inside the **Zoom Strip**, I want my playhead to clamp cleanly at the left and right edges of the current zoom window without automatic edge panning, so that horizontal finger movement maps deterministically to timestamps.
17. As a listener finishing a fine scrub inside the **Zoom Strip**, I want lifting my finger (`ACTION_UP`) to immediately commit the seek position and automatically dismiss the **Zoom Strip**, so that fine positioning completes in a single fluid gesture with zero follow-up taps.
18. As a listener whose touch gesture is interrupted (`ACTION_CANCEL`, such as a system navigation gesture) while scrubbing either the main waveform or the **Zoom Strip**, I want playback position to revert to the pre-scrub timestamp and the **Zoom Strip** to dismiss cleanly, so that aborted gestures never corrupt playback progress.
19. As a listener whose **Long-Form Audio** playback is in progress while the Now Playing sheet is collapsed or track changes occur, I want any active overlay or scrub tooltip to dismiss cleanly with no leaked window state, so that transitions remain glitch-free.
20. As a listener switching between `Standard`, `Squiggly`, and `Waveform` seekbar styles, or between light/dark themes and dynamic cover color schemes, I want the simplified waveform seekbar and read-only **Zoom Strip** to retain contrast safeguards and seamless progress continuity, so that visual polish matches the rest of the app.

## Implementation Decisions

### Domain Model & Vocabulary Alignment
- Follow the updated canonical domain vocabulary: **Highlight Segment** is strictly a visual and haptic indicator on the **Energy Profile** rather than a button-driven jump target; the former Lead-in concept is retired.
- Respect existing architectural decisions: keep the separate external cache, two-stage progressive audio analysis, and Android Custom `View` + full-width floating `PopupWindow` architecture inside the shared player slider host (no XML layout rewrites across the seven Now Playing skins).

### Timeline & Gesture Precision State Machine (Core Logic Module)
- Extend the pure Kotlin timeline controller (`HighlightTimelineController`) to own the gesture-driven **Zoom Strip** state machine alongside its existing timeline, tooltip, haptic, and zoom-window calculations.
- Remove obsolete highlight-jump methods and Lead-in / rewind-grace constants (`nextHighlightTargetMs`, `previousHighlightTargetMs`, `DEFAULT_LEAD_IN_MS`, `DEFAULT_PREVIOUS_REWIND_GRACE_MS`, and unused counter helpers) so no dead navigation logic remains.
- Narrow supported **Zoom Strip** spans to the two active gesture tiers: `TenMinutes` (`10m`) and `TwoMinutes` (`2m`), removing the unused `30m` tier.
- Model the pure gesture state transitions inside the timeline controller with explicit thresholds and hysteresis:
  - **Entry**: Allowed only when `isLongFormAudio(durationMs, longAudioThresholdMs)` is true and upward vertical displacement from touch-down reaches or exceeds the entry threshold (`36 dp`). Stationary holds never trigger zoom entry.
  - **Initial Tier**: Enters `TenMinutes` centered on the current scrub position, anchoring the horizontal drag reference (`anchorRawX`, `anchorFraction`) so zero playhead jump occurs at entry.
  - **Two-Tier Vertical Transitions with Hysteresis**:
    - While in `TenMinutes`, dragging upward to or past the fine-tier threshold (`96 dp`) switches to `TwoMinutes`, re-anchors the window center and horizontal drag reference at the current scrub position (zero jump), and signals a haptic tick.
    - While in `TwoMinutes`, dragging downward below the hysteresis return threshold (`76 dp`) switches back to `TenMinutes`, re-anchors at the current scrub position (zero jump), and signals a haptic tick.
  - **Locked Mode & Clamped Bounds**: Once zoom is active, vertical displacement below `36 dp` stays in `TenMinutes` (never exits back to coarse scrub until release). Horizontal scrubbing computes `targetFraction = (anchorFraction + (rawX - anchorRawX) / stripWidth).coerceIn(0.0, 1.0)` and maps strictly within `[windowStartMs, windowEndMs]` with no edge auto-panning.
  - **Completion**: Release (`ACTION_UP`) produces a commit action with the active scrub timestamp and closes the zoom session; cancellation (`ACTION_CANCEL`) produces a restore action with the pre-scrub timestamp and closes the zoom session.

### Waveform Seekbar & Slider Host UI
- Remove the `24 dp` bottom navigation row (`◀ i/N ▶` capsule and `🔍` button) and all highlight-jump callbacks from the waveform slider container, player slider host (`MusicSlider`), and player controls base (`AbsPlayerControlsFragment`).
- Update the main waveform seekbar view to:
  - Remove the `350 ms` stationary long-press runnable and timer completely.
  - Gate upward-drag zoom activation through the timeline controller's **Long-Form Audio** check.
  - Forward both `rawX` and vertical upward displacement (`downY - event.y`, converted to `dp`) to the zoom session during `ACTION_MOVE`.
  - Keep the minimal scrub tooltip (`H:MM:SS` or `H:MM:SS · 高能 #N`) with zero hint copy and keep boundary-crossing `CLOCK_TICK` haptics.
  - Update the live main waveform playhead cleanly during active zoom scrubbing and auto-dismiss the **Zoom Strip** immediately on `ACTION_UP` and `ACTION_CANCEL`.

### Read-Only Floating Zoom Strip Overlay
- Simplify the full-width floating **Zoom Strip** overlay into a non-focusable, non-interactive read-only transient HUD (`isFocusable = false`, `isTouchable = false` during active touch transfer):
  - Header left: live formatted timestamp (`H:MM:SS`) and secondary detail line (active **Highlight Segment** label + start–end range when inside a highlight, otherwise current window start–end range).
  - Header right: compact read-only two-tier indicator pills (`10m` / `2m`) highlighting the active precision tier using the resolved theme palette; remove the `×` close button and click handlers.
  - Body: high-resolution zoomed waveform bars with playhead indicator.
  - Footer: window start timestamp on the left and window end timestamp on the right; remove the center `◀ ▶` highlight-hop row completely.
- Remove internal touch-scrubbing and focus-promotion logic on release from the popup since the overlay always dismisses automatically on `ACTION_UP` / `ACTION_CANCEL`.
- Trigger a light haptic tick (`CLOCK_TICK`) both when crossing **Highlight Segment** boundaries during zoomed scrubbing and when switching between `10m` and `2m` precision tiers.

### Resources Cleanup
- Remove unused string resources for previous/next highlight jump buttons, open zoom strip button, and close zoom strip button from both default English and Simplified Chinese string tables; retain `highlight_segment_label` (`Highlight #%d` / `高能 #%d`) for the scrub tooltip and **Zoom Strip** header.

## Testing Decisions

- **What makes a good test**: Tests must assert observable external behavior (state outputs, timestamps, window bounds, tier transitions, haptic signals, and clamping invariants) through the public controller API rather than inspecting private view fields or internal helper mechanics.
- **Single JVM testing seam**: Test all timeline and gesture-driven **Zoom Strip** behavior through the existing pure Kotlin `HighlightTimelineController` seam in unit tests:
  - Update existing timeline unit tests to remove tests for retired highlight-jump / Lead-in APIs and the retired `30m` zoom span.
  - Add thorough behavioral tests covering:
    - **Long-Form Audio** gating on zoom entry (short tracks below threshold reject upward-drag entry; tracks at/above threshold accept entry at `≥ 36 dp`).
    - Entry into `TenMinutes` with zero playhead jump and accurate horizontal scrub mapping across 4–8 hour durations with `Long` millisecond precision.
    - Vertical transition from `TenMinutes` to `TwoMinutes` at `≥ 96 dp` with zero playhead jump on re-anchoring and haptic confirmation flag.
    - Hysteresis behavior in the `76–95 dp` band (no oscillation) and smooth return to `TenMinutes` below `76 dp` with zero playhead jump.
    - Locked zoom mode when dragging vertically below `36 dp` (never reverts to coarse scrub mid-gesture).
    - Horizontal clamping at window start/end boundaries (no out-of-window drift or edge auto-pan).
    - Release commit (`ACTION_UP`) signaling dismiss + final timestamp, and cancellation (`ACTION_CANCEL`) signaling dismiss + pre-scrub restoration.
    - Boundary haptic ticks and minimal scrub tooltip formatting (`H:MM:SS` and `H:MM:SS · 高能 #N`) preserved.
- **Prior art**: Existing JUnit tests for the timeline controller (`HighlightTimelineControllerTest`), preference migration (`SeekBarStylePreferenceTest`), color palette contrast (`WaveformColorPaletteTest`), ViewModel profile state (`PlayerViewModelAudioProfileTest`), and acoustic analyzer/cache (`AudioProfileRepositoryTest`).
- **Real-device verification (Pixel 7a)**: Build and install the debug APK on the connected Pixel 7a and verify visually and interactively across Now Playing skins (`Default`, `Expressive`, etc.):
  - Single-row waveform height with zero `◀ i/N ▶` or `🔍` chrome on both the 4h15m FLAC and the 2m short clip.
  - Stationary hold on the 4h15m waveform shows only the minimal tooltip (no zoom popup).
  - Upward drag on the 2m clip never opens the **Zoom Strip**.
  - Continuous press → drag up (`10m`) → drag higher (`2m`) → fine horizontal scrub → release on the 4h15m FLAC commits the exact timestamp and auto-dismisses the **Zoom Strip**.

## Out of Scope

- Changing the acoustic analysis algorithm, **ASMR Binaural** / **General Loudness** scoring weights, **Transient Spike** suppression (`30 s`), gap merging (`25 s`), or binary cache format (`ALGO_VERSION`).
- Changing Now Playing settings options (`Seek bar style`, `Long-form audio threshold`, `Highlight detection mode`, `Clear energy profile cache`).
- Adding manual user bookmarks, custom highlight editing, or keyboard/accessibility jump shortcuts.
- Adding a waveform view to the mini player.
- Modifying any of the seven Now Playing XML layout files.

## Further Notes

- Because the **Zoom Strip** is now purely transient during an active touch stream, the popup window does not need focus acquisition or outside-touch dismissal handling while scrubbing, which also eliminates the previous edge case where collapsing the Now Playing sheet could leave a focused popup behind (the `onHide()` dismissal hook should still remain as a defensive safety net).
- Keep the existing `PlayerViewModel` and `AudioProfileRepository` pipelines completely unchanged so cached profiles on the test device remain immediately valid with zero re-analysis.
