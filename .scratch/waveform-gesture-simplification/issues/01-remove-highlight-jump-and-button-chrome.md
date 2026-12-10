# 01: Single-Row Waveform & Highlight-Jump Removal

**What to build:** Remove all persistent highlight-jump and button-triggered zoom chrome across the timeline controller, waveform container, slider host, player controls base, zoom overlay footer, localized strings, and unit tests so the Waveform seekbar renders as a pure single-row symmetric **Energy Profile** bar with visual **Highlight Segment** emphasis, minimal scrub tooltip (`H:MM:SS` / `H:MM:SS · 高能 #N`), and boundary haptic ticks—with zero `◀ i/N ▶`, `🔍`, or inner `◀ ▶` buttons and zero dead Lead-in jump logic.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

## Acceptance Criteria

- [ ] Obsolete highlight-jump calculations, Lead-in / rewind-grace constants, and jump counter formatting are removed from the timeline controller, and obsolete jump unit tests are removed while all remaining timeline, tooltip, and haptic unit tests pass.
- [ ] The `24 dp` bottom navigation row (`◀ i/N ▶` capsule and `🔍` button) is removed from the waveform slider container so the Waveform seekbar renders strictly as a single-row bar across all seven Now Playing styles.
- [ ] Highlight-jump listener callbacks are removed from the waveform slider container, player slider host, player controls base, and floating **Zoom Strip** footer (`◀ ▶` hop buttons removed).
- [ ] Unused string resources for previous/next highlight jump and open zoom strip are removed from English and Simplified Chinese string tables while keeping `Highlight #%d` / `高能 #%d`.
- [ ] Unit tests and debug Kotlin compilation pass cleanly.
