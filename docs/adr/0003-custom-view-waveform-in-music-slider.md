---
status: accepted
---

# Custom Android View Inside `MusicSlider` and Floating Zoom Strip

We implement the Energy Profile waveform seekbar and compact highlight navigation row as Android Custom `View` components hosted inside `MusicSlider`, paired with a full-width floating overlay (`PopupWindow`) for the Zoom Strip, rather than embedding Jetpack Compose or rewriting all 7 Now Playing XML layouts.

## Considered Options

- **Jetpack Compose (`ComposeView`) inside `MusicSlider`**: Rejected despite the repo's gradual Compose migration (`CONTRIBUTING.md`) because all 7 Now Playing styles are currently XML ViewBinding fragments that animate `musicSlider.progressView` via `View.animateTintColor()`. A lightweight `Canvas` `View` avoids Compose interop/lifecycle overhead inside 7 XML fragments and guarantees 60/120fps scrubbing.
- **Modify all 7 Now Playing XML layouts to place timestamps below a full-width slider**: Rejected because 6 of 7 styles place timestamps inline beside `MusicSlider` with 56dp horizontal guidelines; rewriting every portrait and landscape XML layout would alter established themes and multiply maintenance cost.

## Consequences

- One implementation inside `MusicSlider` (plus a tintable branch in `ViewExt.kt`) automatically supports all 7 Now Playing skins and existing dynamic cover color schemes.
- The Zoom Strip opens as a full-width anchored overlay above `MusicSlider`, preventing layout shifts and overcoming the narrower slider width in inline-timestamp themes.
- `MiniPlayerFragment` remains unaffected and falls back to its standard linear progress bar when the waveform style is selected.
