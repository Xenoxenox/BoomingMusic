# 03: Two-Axis Code Review & Pixel 7a Real-Device Verification

**What to build:** Run parallel two-axis code review (`Standards` + `Spec`) across the full change since the spec baseline commit, resolve any findings, build and install the debug APK onto the rooted Pixel 7a (`3A261JEHN04724`), and verify single-row layout, stationary hold non-triggering, short-track zoom gating, and continuous upward-drag `10m ↔ 2m` fine scrubbing + auto-dismiss on real 4h15m ASMR FLAC hardware playback.

**Blocked by:** 02: Gesture-Only Two-Tier (10m ↔ 2m) Transient Zoom Strip

**Status:** ready-for-agent

## Acceptance Criteria

- [ ] Parallel `Standards` and `Spec` review subagents complete over the branch diff from the baseline commit, and any defects or spec gaps are fixed with green unit tests.
- [ ] `:app:assembleGithubDebug` installs cleanly on Pixel 7a (`3A261JEHN04724`) and renders a single-row waveform with zero `◀ i/N ▶` or `🔍` views across inline-timestamp (`Default`) and `Expressive` skins.
- [ ] Real-device touch verification confirms: stationary hold on 4h15m FLAC does not open **Zoom Strip**; upward drag on 2m short clip does not open **Zoom Strip**; upward drag on 4h15m FLAC enters `10m`, switches to `2m` on higher upward drag, scrubs with second-level precision, commits the new playback position on release, and immediately auto-dismisses the **Zoom Strip**.
- [ ] All tickets and `.scratch/waveform-gesture-simplification/spec.md` are marked `Status: resolved` on a clean working tree.
