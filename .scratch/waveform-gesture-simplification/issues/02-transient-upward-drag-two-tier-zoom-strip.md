# 02: Gesture-Only Two-Tier (10m ↔ 2m) Transient Zoom Strip

**What to build:** Deliver the pure upward-drag transient **Zoom Strip** experience gated strictly to **Long-Form Audio**, driven by a pure gesture precision state machine in the timeline controller (`10m` entry at `≥ 36 dp`, smooth zero-jump transition to `2m` at `≥ 96 dp` with haptic tick, hysteresis return to `10m` below `76 dp`, locked zoom mode until release, window-clamped horizontal scrubbing without edge auto-pan, and automatic commit/restore + popup dismissal on finger release/cancel) paired with a non-interactive read-only **Zoom Strip** HUD (no `×` button, no clickable chips, no `30m` tier, no stationary long-press trigger).

**Blocked by:** 01: Single-Row Waveform & Highlight-Jump Removal

**Status:** ready-for-agent

## Acceptance Criteria

- [ ] Timeline controller narrows **Zoom Strip** spans to `10m` and `2m` and exposes a pure gesture session API tested via TDD for: **Long-Form Audio** entry gating, `≥ 36 dp` `10m` entry with zero playhead jump, `≥ 96 dp` transition to `2m` with zero jump + haptic signal, `[76 dp, 96 dp)` hysteresis stability, `< 76 dp` return to `10m` with zero jump + haptic signal, locked zoom state even when dragging below `36 dp`, horizontal window boundary clamping (with zero dead-zone on reversal), highlight boundary haptic detection, commit on release, and pre-scrub restoration on cancel.
- [ ] Stationary long-press zoom triggering (`350 ms`) is removed from the main waveform seekbar; holding still only shows the minimal scrub tooltip.
- [ ] Upward drag (`≥ 36 dp`) opens the **Zoom Strip** only on **Long-Form Audio** tracks and continuously drives horizontal fine scrubbing and vertical `10m ↔ 2m` tier switching until finger release.
- [ ] Floating **Zoom Strip** renders as a non-focusable, non-touchable read-only HUD showing live timestamp, active **Highlight Segment** range (or window range), read-only `10m` / `2m` active tier pills, zoomed waveform + playhead, and window start/end timestamps—with no `×` close button or clickable chips—and automatically dismisses on `ACTION_UP` and `ACTION_CANCEL`.
- [ ] Unused `close_zoom_strip` string resource is removed from English and Simplified Chinese string tables, and all unit tests + debug Kotlin compilation pass.
