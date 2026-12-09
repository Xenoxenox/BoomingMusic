---
status: accepted
---

# Two-Stage Progressive Audio Analysis for Long-Form Recordings

We decode and analyze audio in two stages—a fast seek-sampled Stage 1 coarse profile (~1–3 s target) followed by low-priority background Stage 2 refinement persisted to local cache—with automatic fallback to single-stage left-to-right streaming decode for formats without reliable random seek.

## Considered Options

- **Single-pass full PCM decode before rendering**: Rejected because primary target files are 1.5–4.0 GB lossless FLAC ASMR recordings (4–5 hours); full decode on mobile hardware can take 15–40 seconds, leaving users waiting without highlight navigation on first open.
- **Coarse seek-sampling only**: Rejected because sparse sampling misses shorter highlight transitions and cannot supply second-level resolution required by the Zoom Strip.

## Consequences

- Playback always starts immediately with zero blocking; users see the full-track Energy Profile and preliminary Highlight Segments within seconds.
- Cache entries track refinement state (`coarse` vs `refined`) so interrupted Stage 2 jobs resume cleanly on next open while already-refined files load instantaneously.
