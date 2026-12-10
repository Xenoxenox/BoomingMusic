# 03: Two-Axis Code Review & Pixel 7a Real-Device Verification

**What to build:** Run parallel two-axis code review (`Standards` + `Spec`) across the full change since the spec baseline commit, resolve any findings, build and install the debug APK onto the rooted Pixel 7a (`3A261JEHN04724`), and verify single-row layout, stationary hold non-triggering, short-track zoom gating, and continuous upward-drag `10m ↔ 2m` fine scrubbing + auto-dismiss on real 4h15m ASMR FLAC hardware playback.

**Blocked by:** 02: Gesture-Only Two-Tier (10m ↔ 2m) Transient Zoom Strip

**Status:** resolved

## Acceptance Criteria

- [x] Parallel `Standards` and `Spec` review subagents complete over the branch diff from the baseline commit, and any defects or spec gaps are fixed with green unit tests.
- [x] `:app:assembleGithubDebug` installs cleanly on Pixel 7a (`3A261JEHN04724`) and renders a single-row waveform with zero `◀ i/N ▶` or `🔍` views across inline-timestamp (`Default`) and `Expressive` skins.
- [x] Real-device touch verification confirms: stationary hold on 4h15m FLAC does not open **Zoom Strip**; upward drag on 2m short clip does not open **Zoom Strip**; upward drag on 4h15m FLAC enters `10m`, switches to `2m` on higher upward drag, scrubs with second-level precision, commits the new playback position on release, and immediately auto-dismisses the **Zoom Strip**.
- [x] All tickets and `.scratch/waveform-gesture-simplification/spec.md` are marked `Status: resolved` on a clean working tree.

## Comments

- Two-axis code review (`Standards` + `Spec`) fixes landed in `890b326b`, **87/87** unit tests passed across all 9 suites, and `:app:assembleGithubDebug` built cleanly.
- Verified end-to-end on Pixel 7a (`3A261JEHN04724`): single-row `38dp` `progressSlider` confirmed in `Expressive` (`5h28m` ASMR track) and `Default` (`2m` short clip) skins with zero `◀ i/N ▶` / `🔍` views; `700ms` stationary hold showed only minimal `2:44:00` tooltip; highlight hover showed `3:07:42 · 高能 #9`; upward drag entered read-only `[10m]` HUD -> higher upward drag transitioned smoothly to `[2m]` HUD -> release committed `2:45:55` (`9,955,119 ms` in `media_session`) and auto-dismissed immediately; upward drag on `suzu_short_2m.flac` (`2:00`) stayed plain without opening **Zoom Strip**.
