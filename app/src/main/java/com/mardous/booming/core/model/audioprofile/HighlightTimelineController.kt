package com.mardous.booming.core.model.audioprofile

import java.util.Locale
import kotlin.math.roundToLong

class HighlightTimelineController {

    data class TimelineModel(
        val barCount: Int,
        val barHeights: FloatArray,
        val barHighlights: BooleanArray,
        val playedFraction: Double,
        val isLongFormAudio: Boolean,
        val visibleHighlights: List<HighlightSegment>,
        val activeHighlightIndex: Int?,
        val totalHighlights: Int
    )

    data class ScrubState(
        val positionMs: Long,
        val activeHighlight: HighlightSegment?,
        val tooltipText: String,
        val shouldTriggerHaptic: Boolean
    )

    enum class ZoomSpan(val durationMs: Long, val label: String) {
        TwoMinutes(120_000L, "2m"),
        TenMinutes(600_000L, "10m")
    }

    data class ZoomGestureSession(
        val span: ZoomSpan,
        val windowStartMs: Long,
        val windowEndMs: Long,
        val positionMs: Long,
        val preScrubPositionMs: Long,
        val anchorRawX: Float,
        val anchorFraction: Double,
        val activeHighlight: HighlightSegment?
    )

    data class ZoomGestureUpdate(
        val session: ZoomGestureSession,
        val tierChanged: Boolean,
        val shouldTriggerHaptic: Boolean
    )

    data class ZoomWindow(
        val startMs: Long,
        val endMs: Long
    )

    data class ZoomStripModel(
        val windowStartMs: Long,
        val windowEndMs: Long,
        val span: ZoomSpan,
        val barCount: Int,
        val barHeights: FloatArray,
        val barHighlights: BooleanArray,
        val playheadFraction: Double
    )

    fun isLongFormAudio(
        durationMs: Long,
        longAudioThresholdMs: Long = DEFAULT_LONG_AUDIO_THRESHOLD_MS
    ): Boolean {
        val effectiveThreshold = longAudioThresholdMs.coerceAtLeast(0L)
        return durationMs > 0L && durationMs >= effectiveThreshold
    }

    fun filterVisibleHighlights(
        durationMs: Long,
        highlights: List<HighlightSegment>,
        longAudioThresholdMs: Long = DEFAULT_LONG_AUDIO_THRESHOLD_MS
    ): List<HighlightSegment> {
        if (!isLongFormAudio(durationMs, longAudioThresholdMs) || highlights.isEmpty()) {
            return emptyList()
        }
        return highlights.sortedBy { it.startMs }
    }

    fun buildTimeline(
        durationMs: Long,
        positionMs: Long,
        profile: EnergyProfile?,
        highlights: List<HighlightSegment>,
        barCount: Int,
        longAudioThresholdMs: Long = DEFAULT_LONG_AUDIO_THRESHOLD_MS
    ): TimelineModel {
        val safeBarCount = barCount.coerceAtLeast(0)
        val longForm = isLongFormAudio(durationMs, longAudioThresholdMs)
        val visibleHighlights = filterVisibleHighlights(durationMs, highlights, longAudioThresholdMs)
        val rawBars = if (profile != null && durationMs > 0L && safeBarCount > 0) {
            profile.sampleBars(0L, durationMs, safeBarCount)
        } else {
            FloatArray(safeBarCount)
        }
        val barHeights = normalizeBars(rawBars)
        val barHighlights = computeBarHighlights(
            windowStartMs = 0L,
            windowEndMs = durationMs.coerceAtLeast(0L),
            barCount = safeBarCount,
            visibleHighlights = visibleHighlights
        )
        val playedFraction = if (durationMs > 0L) {
            positionMs.coerceIn(0L, durationMs).toDouble() / durationMs.toDouble()
        } else {
            0.0
        }
        val activeHighlight = visibleHighlights.firstOrNull { it.contains(positionMs) }

        return TimelineModel(
            barCount = safeBarCount,
            barHeights = barHeights,
            barHighlights = barHighlights,
            playedFraction = playedFraction,
            isLongFormAudio = longForm,
            visibleHighlights = visibleHighlights,
            activeHighlightIndex = activeHighlight?.index,
            totalHighlights = visibleHighlights.size
        )
    }

    fun scrubPositionMs(fraction: Double, durationMs: Long): Long {
        if (durationMs <= 0L || !fraction.isFinite()) return 0L
        val clamped = fraction.coerceIn(0.0, 1.0)
        return (clamped * durationMs.toDouble()).roundToLong().coerceIn(0L, durationMs)
    }

    fun findHighlightAt(
        positionMs: Long,
        durationMs: Long,
        highlights: List<HighlightSegment>,
        longAudioThresholdMs: Long = DEFAULT_LONG_AUDIO_THRESHOLD_MS
    ): HighlightSegment? {
        if (!isLongFormAudio(durationMs, longAudioThresholdMs) || highlights.isEmpty()) {
            return null
        }
        return highlights.firstOrNull { it.contains(positionMs) }
    }

    fun formatDuration(positionMs: Long): String {
        val totalSeconds = positionMs.coerceAtLeast(0L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
        }
    }

    fun formatScrubTooltip(
        positionMs: Long,
        activeHighlight: HighlightSegment?,
        highlightLabelFormatter: ((Int) -> String)? = null
    ): String {
        val timestamp = formatDuration(positionMs)
        if (activeHighlight == null) return timestamp
        val label = highlightLabelFormatter?.invoke(activeHighlight.index)
            ?: "高能 #${activeHighlight.index}"
        return "$timestamp · $label"
    }

    fun shouldTriggerHighlightHaptic(
        previousHighlight: HighlightSegment?,
        currentHighlight: HighlightSegment?
    ): Boolean {
        return currentHighlight != null && currentHighlight.index != previousHighlight?.index
    }

    fun updateScrubState(
        fraction: Double,
        durationMs: Long,
        highlights: List<HighlightSegment>,
        previousHighlight: HighlightSegment?,
        longAudioThresholdMs: Long = DEFAULT_LONG_AUDIO_THRESHOLD_MS,
        highlightLabelFormatter: ((Int) -> String)? = null
    ): ScrubState {
        val positionMs = scrubPositionMs(fraction, durationMs)
        val active = findHighlightAt(positionMs, durationMs, highlights, longAudioThresholdMs)
        return ScrubState(
            positionMs = positionMs,
            activeHighlight = active,
            tooltipText = formatScrubTooltip(positionMs, active, highlightLabelFormatter),
            shouldTriggerHaptic = shouldTriggerHighlightHaptic(previousHighlight, active)
        )
    }

    fun computeZoomWindow(
        centerMs: Long,
        durationMs: Long,
        span: ZoomSpan
    ): ZoomWindow {
        if (durationMs <= 0L) return ZoomWindow(0L, 0L)
        val effectiveSpan = span.durationMs.coerceAtLeast(1L).coerceAtMost(durationMs)
        if (durationMs <= effectiveSpan) {
            return ZoomWindow(0L, durationMs)
        }
        val clampedCenter = centerMs.coerceIn(0L, durationMs)
        val halfSpan = effectiveSpan / 2L
        var startMs = clampedCenter - halfSpan
        var endMs = startMs + effectiveSpan
        if (startMs < 0L) {
            startMs = 0L
            endMs = effectiveSpan
        }
        if (endMs > durationMs) {
            endMs = durationMs
            startMs = (durationMs - effectiveSpan).coerceAtLeast(0L)
        }
        return ZoomWindow(startMs, endMs)
    }

    fun buildZoomStrip(
        centerMs: Long,
        positionMs: Long,
        durationMs: Long,
        span: ZoomSpan,
        profile: EnergyProfile?,
        highlights: List<HighlightSegment>,
        barCount: Int,
        longAudioThresholdMs: Long = DEFAULT_LONG_AUDIO_THRESHOLD_MS
    ): ZoomStripModel = buildZoomStrip(
        window = computeZoomWindow(centerMs, durationMs, span),
        positionMs = positionMs,
        durationMs = durationMs,
        span = span,
        profile = profile,
        highlights = highlights,
        barCount = barCount,
        longAudioThresholdMs = longAudioThresholdMs
    )

    fun buildZoomStrip(
        window: ZoomWindow,
        positionMs: Long,
        durationMs: Long,
        span: ZoomSpan,
        profile: EnergyProfile?,
        highlights: List<HighlightSegment>,
        barCount: Int,
        longAudioThresholdMs: Long = DEFAULT_LONG_AUDIO_THRESHOLD_MS
    ): ZoomStripModel {
        val safeBarCount = barCount.coerceAtLeast(0)
        val clampedStart = window.startMs.coerceAtLeast(0L)
        val clampedEnd = window.endMs.coerceAtLeast(clampedStart)
        val visibleHighlights = filterVisibleHighlights(durationMs, highlights, longAudioThresholdMs)
        val rawBars = if (profile != null && clampedEnd > clampedStart && safeBarCount > 0) {
            profile.sampleBars(clampedStart, clampedEnd, safeBarCount)
        } else {
            FloatArray(safeBarCount)
        }
        val barHeights = normalizeBars(rawBars)
        val barHighlights = computeBarHighlights(
            windowStartMs = clampedStart,
            windowEndMs = clampedEnd,
            barCount = safeBarCount,
            visibleHighlights = visibleHighlights
        )
        val playheadFraction = fractionInWindow(positionMs, clampedStart, clampedEnd)
        return ZoomStripModel(
            windowStartMs = clampedStart,
            windowEndMs = clampedEnd,
            span = span,
            barCount = safeBarCount,
            barHeights = barHeights,
            barHighlights = barHighlights,
            playheadFraction = playheadFraction
        )
    }

    fun zoomTouchToPositionMs(
        fraction: Double,
        windowStartMs: Long,
        windowEndMs: Long
    ): Long {
        val safeStart = windowStartMs.coerceAtLeast(0L)
        if (windowEndMs <= safeStart || !fraction.isFinite()) return safeStart
        val clamped = fraction.coerceIn(0.0, 1.0)
        val span = (windowEndMs - safeStart).toDouble()
        return (safeStart + (clamped * span).roundToLong()).coerceIn(safeStart, windowEndMs)
    }

    fun tryEnterZoomSession(
        upwardDp: Float,
        initialRawX: Float,
        currentPositionMs: Long,
        preScrubPositionMs: Long,
        durationMs: Long,
        highlights: List<HighlightSegment>,
        longAudioThresholdMs: Long = DEFAULT_LONG_AUDIO_THRESHOLD_MS
    ): ZoomGestureSession? {
        if (!isLongFormAudio(durationMs, longAudioThresholdMs) ||
            !upwardDp.isFinite() ||
            upwardDp < ZOOM_ENTRY_UPWARD_DP
        ) {
            return null
        }
        val clampedPos = currentPositionMs.coerceIn(0L, durationMs)
        val clampedPreScrub = preScrubPositionMs.coerceIn(0L, durationMs)
        val initialSpan = ZoomSpan.TenMinutes
        val window = computeZoomWindow(clampedPos, durationMs, initialSpan)
        val anchorFraction = fractionInWindow(clampedPos, window.startMs, window.endMs)
        val activeHighlight = findHighlightAt(clampedPos, durationMs, highlights, longAudioThresholdMs)
        return ZoomGestureSession(
            span = initialSpan,
            windowStartMs = window.startMs,
            windowEndMs = window.endMs,
            positionMs = clampedPos,
            preScrubPositionMs = clampedPreScrub,
            anchorRawX = if (initialRawX.isFinite()) initialRawX else 0f,
            anchorFraction = anchorFraction,
            activeHighlight = activeHighlight
        )
    }

    fun updateZoomSession(
        session: ZoomGestureSession,
        rawX: Float,
        upwardDp: Float,
        stripWidthPx: Float,
        durationMs: Long,
        highlights: List<HighlightSegment>,
        longAudioThresholdMs: Long = DEFAULT_LONG_AUDIO_THRESHOLD_MS
    ): ZoomGestureUpdate {
        val safeWidth = if (stripWidthPx.isFinite()) stripWidthPx.coerceAtLeast(1f) else 1f
        val safeRawX = if (rawX.isFinite()) rawX else session.anchorRawX
        val unclampedFraction = session.anchorFraction + ((safeRawX - session.anchorRawX) / safeWidth).toDouble()
        val clampedFraction = unclampedFraction.coerceIn(0.0, 1.0)
        val newPositionMs = zoomTouchToPositionMs(clampedFraction, session.windowStartMs, session.windowEndMs)

        var nextAnchorFraction = session.anchorFraction
        var nextAnchorRawX = session.anchorRawX
        if (unclampedFraction < 0.0 || unclampedFraction > 1.0) {
            nextAnchorFraction = clampedFraction
            nextAnchorRawX = safeRawX
        }

        val (nextSpan, tierChanged) = when {
            session.span == ZoomSpan.TenMinutes && upwardDp.isFinite() && upwardDp >= ZOOM_FINE_UPWARD_DP ->
                ZoomSpan.TwoMinutes to true
            session.span == ZoomSpan.TwoMinutes && upwardDp.isFinite() && upwardDp < ZOOM_COARSE_RETURN_UPWARD_DP ->
                ZoomSpan.TenMinutes to true
            else -> session.span to false
        }

        val nextWindow = if (tierChanged) {
            computeZoomWindow(newPositionMs, durationMs, nextSpan).also { window ->
                nextAnchorRawX = safeRawX
                nextAnchorFraction = fractionInWindow(newPositionMs, window.startMs, window.endMs)
            }
        } else {
            ZoomWindow(session.windowStartMs, session.windowEndMs)
        }

        val nextHighlight = findHighlightAt(newPositionMs, durationMs, highlights, longAudioThresholdMs)
        val highlightHaptic = shouldTriggerHighlightHaptic(session.activeHighlight, nextHighlight)
        val updatedSession = ZoomGestureSession(
            span = nextSpan,
            windowStartMs = nextWindow.startMs,
            windowEndMs = nextWindow.endMs,
            positionMs = newPositionMs,
            preScrubPositionMs = session.preScrubPositionMs,
            anchorRawX = nextAnchorRawX,
            anchorFraction = nextAnchorFraction,
            activeHighlight = nextHighlight
        )
        return ZoomGestureUpdate(
            session = updatedSession,
            tierChanged = tierChanged,
            shouldTriggerHaptic = tierChanged || highlightHaptic
        )
    }

    fun finishZoomSession(session: ZoomGestureSession): Long = session.positionMs

    fun cancelZoomSession(session: ZoomGestureSession): Long = session.preScrubPositionMs

    private fun fractionInWindow(positionMs: Long, windowStartMs: Long, windowEndMs: Long): Double {
        val windowSpan = windowEndMs - windowStartMs
        return if (windowSpan > 0L) {
            (positionMs.coerceIn(windowStartMs, windowEndMs) - windowStartMs).toDouble() /
                windowSpan.toDouble()
        } else {
            0.0
        }
    }

    private fun normalizeBars(rawBars: FloatArray): FloatArray {
        if (rawBars.isEmpty()) return rawBars
        var maxValue = 0f
        for (value in rawBars) {
            if (value.isFinite() && value > maxValue) {
                maxValue = value
            }
        }
        val scale = if (maxValue > 1f) 1f / maxValue else 1f
        return FloatArray(rawBars.size) { index ->
            val value = rawBars[index]
            if (value.isFinite() && value > 0f) {
                (value * scale).coerceIn(0f, 1f)
            } else {
                0f
            }
        }
    }

    private fun computeBarHighlights(
        windowStartMs: Long,
        windowEndMs: Long,
        barCount: Int,
        visibleHighlights: List<HighlightSegment>
    ): BooleanArray {
        if (barCount <= 0) return BooleanArray(0)
        if (windowEndMs <= windowStartMs || visibleHighlights.isEmpty()) {
            return BooleanArray(barCount)
        }
        val spanDouble = (windowEndMs - windowStartMs).toDouble()
        val barCountDouble = barCount.toDouble()
        return BooleanArray(barCount) { index ->
            val barStartMs = windowStartMs.toDouble() + (index.toDouble() * spanDouble) / barCountDouble
            val barEndMs = windowStartMs.toDouble() + ((index + 1).toDouble() * spanDouble) / barCountDouble
            visibleHighlights.any { seg ->
                seg.startMs.toDouble() < barEndMs && seg.endMs.toDouble() > barStartMs
            }
        }
    }

    companion object {
        const val DEFAULT_LONG_AUDIO_THRESHOLD_MINUTES = 15
        const val DEFAULT_LONG_AUDIO_THRESHOLD_MS = DEFAULT_LONG_AUDIO_THRESHOLD_MINUTES * 60_000L
        const val ZOOM_ENTRY_UPWARD_DP = 36f
        const val ZOOM_FINE_UPWARD_DP = 96f
        const val ZOOM_COARSE_RETURN_UPWARD_DP = 76f
    }
}
