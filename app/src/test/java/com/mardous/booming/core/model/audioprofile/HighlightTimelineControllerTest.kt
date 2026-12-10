package com.mardous.booming.core.model.audioprofile

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightTimelineControllerTest {

    private val controller = HighlightTimelineController()

    @Test
    fun `EnergyProfile sampleBars resamples windows and compares content in equals and hashCode`() {
        val a = EnergyProfile(
            durationMs = 4_000L,
            bucketDurationMs = 1_000L,
            rmsBuckets = floatArrayOf(0.1f, 0.9f, 0.2f, 0.4f),
            isRefined = true
        )
        val b = EnergyProfile(
            durationMs = 4_000L,
            bucketDurationMs = 1_000L,
            rmsBuckets = floatArrayOf(0.1f, 0.9f, 0.2f, 0.4f),
            isRefined = true
        )

        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertArrayEquals(floatArrayOf(0.9f, 0.4f), a.sampleBars(0L, 4_000L, 2), 1e-6f)
        assertArrayEquals(floatArrayOf(0.9f, 0.2f), a.sampleBars(1_000L, 3_000L, 2), 1e-6f)
    }

    @Test
    fun `tracks below default 15m Long-Form Audio threshold hide highlights while custom threshold enables them`() {
        val highlights = listOf(
            HighlightSegment(index = 1, startMs = 120_000L, endMs = 180_000L, peakScore = 0.9f, averageScore = 0.7f)
        )
        val shortProfile = EnergyProfile(
            durationMs = 899_000L,
            bucketDurationMs = 1_000L,
            rmsBuckets = FloatArray(899) { 0.4f },
            isRefined = true
        )

        val gatedTimeline = controller.buildTimeline(
            durationMs = 899_000L,
            positionMs = 150_000L,
            profile = shortProfile,
            highlights = highlights,
            barCount = 10
        )

        assertFalse(gatedTimeline.isLongFormAudio)
        assertTrue(gatedTimeline.visibleHighlights.isEmpty())
        assertTrue(gatedTimeline.barHighlights.none { it })
        assertNull(gatedTimeline.activeHighlightIndex)
        assertEquals(0, gatedTimeline.totalHighlights)

        val exactThresholdTimeline = controller.buildTimeline(
            durationMs = 900_000L,
            positionMs = 150_000L,
            profile = shortProfile.copy(durationMs = 900_000L, rmsBuckets = FloatArray(900) { 0.4f }),
            highlights = highlights,
            barCount = 10
        )
        assertTrue(exactThresholdTimeline.isLongFormAudio)
        assertEquals(1, exactThresholdTimeline.visibleHighlights.size)
        assertEquals(1, exactThresholdTimeline.activeHighlightIndex)

        val customThresholdTimeline = controller.buildTimeline(
            durationMs = 360_000L,
            positionMs = 150_000L,
            profile = shortProfile.copy(durationMs = 360_000L, rmsBuckets = FloatArray(360) { 0.4f }),
            highlights = highlights,
            barCount = 10,
            longAudioThresholdMs = 5 * 60_000L
        )
        assertTrue(customThresholdTimeline.isLongFormAudio)
        assertEquals(1, customThresholdTimeline.totalHighlights)
    }

    @Test
    fun `8-hour timeline preserves Long precision for playedFraction, normalized bars, and highlight mask`() {
        val eightHoursMs = 28_800_000L
        val bucketMs = 60_000L // 480 buckets across 8 hours
        val buckets = FloatArray(480) { index ->
            if (index in 240 until 246) 0.95f else 0.25f
        }
        val profile = EnergyProfile(
            durationMs = eightHoursMs,
            bucketDurationMs = bucketMs,
            rmsBuckets = buckets,
            isRefined = true
        )
        val highlights = listOf(
            HighlightSegment(
                index = 1,
                startMs = 14_400_000L,
                endMs = 14_760_000L,
                peakScore = 0.95f,
                averageScore = 0.90f
            )
        )

        val midpoint = controller.buildTimeline(
            durationMs = eightHoursMs,
            positionMs = 14_400_000L,
            profile = profile,
            highlights = highlights,
            barCount = 8
        )

        assertTrue(midpoint.isLongFormAudio)
        assertEquals(0.5, midpoint.playedFraction, 1e-9)
        assertEquals(1, midpoint.activeHighlightIndex)
        assertEquals(1, midpoint.totalHighlights)
        assertEquals(8, midpoint.barCount)
        assertFalse(midpoint.barHighlights[3])
        assertTrue(midpoint.barHighlights[4])
        assertTrue(midpoint.barHeights[4] > midpoint.barHeights[3])
        assertTrue(midpoint.barHeights.all { it in 0f..1f })

        val nearEnd = controller.buildTimeline(
            durationMs = eightHoursMs,
            positionMs = 28_799_000L,
            profile = profile,
            highlights = highlights,
            barCount = 8
        )
        assertEquals(28_799_000.0 / 28_800_000.0, nearEnd.playedFraction, 1e-12)
        assertTrue(nearEnd.playedFraction < 1.0)
    }

    @Test
    fun `scrubPositionMs maps Double fraction across 8-hour track and clamps invalid inputs`() {
        val eightHoursMs = 28_800_000L

        assertEquals(14_400_000L, controller.scrubPositionMs(0.5, eightHoursMs))
        assertEquals(21_600_000L, controller.scrubPositionMs(0.75, eightHoursMs))
        assertEquals(0L, controller.scrubPositionMs(-0.25, eightHoursMs))
        assertEquals(eightHoursMs, controller.scrubPositionMs(1.25, eightHoursMs))
        assertEquals(0L, controller.scrubPositionMs(Double.NaN, eightHoursMs))
        assertEquals(0L, controller.scrubPositionMs(0.5, 0L))
    }

    @Test
    fun `scrub tooltip formats timestamp with active Highlight Segment label and gates short tracks`() {
        val longDurationMs = 18_000_000L // 5h
        val highlight3 = HighlightSegment(3, 8_000_000L, 8_200_000L, 0.9f, 0.8f)
        val highlights = listOf(highlight3)
        val posMs = 8_075_000L // 2:14:35

        assertNull(controller.findHighlightAt(7_500_000L, longDurationMs, highlights))
        assertEquals("2:05:00", controller.formatScrubTooltip(7_500_000L, null))
        assertEquals(highlight3, controller.findHighlightAt(posMs, longDurationMs, highlights))
        assertEquals("2:14:35 · 高能 #3", controller.formatScrubTooltip(posMs, highlight3))
        assertEquals(
            "2:14:35 · Highlight #3",
            controller.formatScrubTooltip(posMs, highlight3) { idx -> "Highlight #$idx" }
        )

        val shortDurationMs = 300_000L // 5m
        val shortHighlight = listOf(HighlightSegment(1, 120_000L, 160_000L, 0.9f, 0.8f))
        assertNull(controller.findHighlightAt(125_000L, shortDurationMs, shortHighlight))
        assertEquals("2:05", controller.formatScrubTooltip(125_000L, null))
    }

    @Test
    fun `boundary-crossing haptic triggers only when entering or switching Highlight Segments`() {
        val durationMs = 1_800_000L // 30m
        val h1 = HighlightSegment(1, 300_000L, 420_000L, 0.8f, 0.7f)
        val h2 = HighlightSegment(2, 900_000L, 1_020_000L, 0.9f, 0.8f)
        val highlights = listOf(h1, h2)

        assertFalse(controller.shouldTriggerHighlightHaptic(null, null))
        assertTrue(controller.shouldTriggerHighlightHaptic(null, h1))
        assertFalse(controller.shouldTriggerHighlightHaptic(h1, h1))
        assertTrue(controller.shouldTriggerHighlightHaptic(h1, h2))
        assertFalse(controller.shouldTriggerHighlightHaptic(h2, null))

        // Dragging outside -> entering h1 -> staying in h1 -> leaving h1 -> entering h2
        val step1 = controller.updateScrubState(0.05, durationMs, highlights, previousHighlight = null)
        assertFalse(step1.shouldTriggerHaptic)
        assertNull(step1.activeHighlight)

        val step2 = controller.updateScrubState(0.20, durationMs, highlights, previousHighlight = step1.activeHighlight)
        assertTrue(step2.shouldTriggerHaptic)
        assertEquals(h1, step2.activeHighlight)
        assertEquals("6:00 · 高能 #1", step2.tooltipText)

        val step3 = controller.updateScrubState(0.22, durationMs, highlights, previousHighlight = step2.activeHighlight)
        assertFalse(step3.shouldTriggerHaptic)
        assertEquals(h1, step3.activeHighlight)

        val step4 = controller.updateScrubState(0.52, durationMs, highlights, previousHighlight = step3.activeHighlight)
        assertTrue(step4.shouldTriggerHaptic)
        assertEquals(h2, step4.activeHighlight)
    }

    @Test
    fun `Zoom Strip clamps 2m and 10m windows within track bounds on 8-hour track`() {
        val eightHoursMs = 28_800_000L

        assertEquals(120_000L, HighlightTimelineController.ZoomSpan.TwoMinutes.durationMs)
        assertEquals(600_000L, HighlightTimelineController.ZoomSpan.TenMinutes.durationMs)
        assertEquals(2, HighlightTimelineController.ZoomSpan.entries.size)

        // Centered in middle of 8h track with 10m span -> [14_100_000, 14_700_000]
        val mid10m = controller.computeZoomWindow(
            centerMs = 14_400_000L,
            durationMs = eightHoursMs,
            span = HighlightTimelineController.ZoomSpan.TenMinutes
        )
        assertEquals(14_100_000L, mid10m.startMs)
        assertEquals(14_700_000L, mid10m.endMs)

        // Near start with 10m span -> clamped to [0, 600_000]
        val start10m = controller.computeZoomWindow(
            centerMs = 100_000L,
            durationMs = eightHoursMs,
            span = HighlightTimelineController.ZoomSpan.TenMinutes
        )
        assertEquals(0L, start10m.startMs)
        assertEquals(600_000L, start10m.endMs)

        // Near end with 2m span -> clamped to [28_680_000, 28_800_000]
        val end2m = controller.computeZoomWindow(
            centerMs = 28_790_000L,
            durationMs = eightHoursMs,
            span = HighlightTimelineController.ZoomSpan.TwoMinutes
        )
        assertEquals(28_680_000L, end2m.startMs)
        assertEquals(eightHoursMs, end2m.endMs)

        // Track shorter than 10m span -> clamped to [0, durationMs]
        val shortTrack = controller.computeZoomWindow(
            centerMs = 150_000L,
            durationMs = 300_000L,
            span = HighlightTimelineController.ZoomSpan.TenMinutes
        )
        assertEquals(0L, shortTrack.startMs)
        assertEquals(300_000L, shortTrack.endMs)
    }

    @Test
    fun `Zoom Strip extracts local bars and highlight flags and maps touch fraction to exact Long ms`() {
        val eightHoursMs = 28_800_000L
        val bucketMs = 10_000L // 2880 buckets across 8h
        val buckets = FloatArray(2880) { index ->
            // High energy in [28_320_000, 28_440_000) -> indices 2832..2843
            if (index in 2832 until 2844) 0.9f else 0.2f
        }
        val profile = EnergyProfile(
            durationMs = eightHoursMs,
            bucketDurationMs = bucketMs,
            rmsBuckets = buckets,
            isRefined = true
        )
        val highlights = listOf(
            HighlightSegment(1, 28_320_000L, 28_440_000L, 0.9f, 0.85f)
        )

        // Window for center = 28_500_000L with 10m span (600_000ms) -> [28_200_000, 28_800_000]
        // 5 bars, each 120_000ms:
        // bar 0: [28_200_000, 28_320_000) -> normal (0.2)
        // bar 1: [28_320_000, 28_440_000) -> highlight (0.9)
        // bar 2..4 -> normal (0.2)
        val zoomStrip = controller.buildZoomStrip(
            centerMs = 28_500_000L,
            positionMs = 28_380_000L,
            durationMs = eightHoursMs,
            span = HighlightTimelineController.ZoomSpan.TenMinutes,
            profile = profile,
            highlights = highlights,
            barCount = 5
        )

        assertEquals(28_200_000L, zoomStrip.windowStartMs)
        assertEquals(28_800_000L, zoomStrip.windowEndMs)
        assertEquals(0.3, zoomStrip.playheadFraction, 1e-9)
        assertFalse(zoomStrip.barHighlights[0])
        assertTrue(zoomStrip.barHighlights[1])
        assertFalse(zoomStrip.barHighlights[2])
        assertEquals(0.9f, zoomStrip.barHeights[1], 1e-6f)
        assertEquals(0.2f, zoomStrip.barHeights[0], 1e-6f)

        assertEquals(
            28_200_000L,
            controller.zoomTouchToPositionMs(0.0, zoomStrip.windowStartMs, zoomStrip.windowEndMs)
        )
        assertEquals(
            28_500_000L,
            controller.zoomTouchToPositionMs(0.5, zoomStrip.windowStartMs, zoomStrip.windowEndMs)
        )
        assertEquals(
            28_800_000L,
            controller.zoomTouchToPositionMs(1.0, zoomStrip.windowStartMs, zoomStrip.windowEndMs)
        )
    }

    @Test
    fun `tryEnterZoomSession gates on Long-Form Audio and 36dp upward threshold and enters 10m with zero playhead jump`() {
        val longDurationMs = 15_300_000L // 4h15m
        val shortDurationMs = 600_000L // 10m < 15m default threshold
        val h1 = HighlightSegment(1, 7_100_000L, 7_300_000L, 0.9f, 0.8f)

        // Short track rejects upward drag even well above threshold
        assertNull(
            controller.tryEnterZoomSession(
                upwardDp = 48f,
                initialRawX = 500f,
                currentPositionMs = 300_000L,
                preScrubPositionMs = 120_000L,
                durationMs = shortDurationMs,
                highlights = listOf(h1)
            )
        )

        // Below 36dp or non-finite upwardDp rejects entry on Long-Form Audio
        assertNull(
            controller.tryEnterZoomSession(
                upwardDp = 35.9f,
                initialRawX = 500f,
                currentPositionMs = 7_200_000L,
                preScrubPositionMs = 1_000_000L,
                durationMs = longDurationMs,
                highlights = listOf(h1)
            )
        )
        assertNull(
            controller.tryEnterZoomSession(
                upwardDp = Float.NaN,
                initialRawX = 500f,
                currentPositionMs = 7_200_000L,
                preScrubPositionMs = 1_000_000L,
                durationMs = longDurationMs,
                highlights = listOf(h1)
            )
        )

        // At 36dp on Long-Form Audio -> enters TenMinutes centered with zero jump
        val session = controller.tryEnterZoomSession(
            upwardDp = HighlightTimelineController.ZOOM_ENTRY_UPWARD_DP,
            initialRawX = 540f,
            currentPositionMs = 7_200_000L,
            preScrubPositionMs = 1_000_000L,
            durationMs = longDurationMs,
            highlights = listOf(h1)
        )!!

        assertEquals(HighlightTimelineController.ZoomSpan.TenMinutes, session.span)
        assertEquals(6_900_000L, session.windowStartMs)
        assertEquals(7_500_000L, session.windowEndMs)
        assertEquals(7_200_000L, session.positionMs)
        assertEquals(1_000_000L, session.preScrubPositionMs)
        assertEquals(540f, session.anchorRawX, 1e-6f)
        assertEquals(0.5, session.anchorFraction, 1e-9)
        assertEquals(h1, session.activeHighlight)
        assertEquals(
            7_200_000L,
            controller.zoomTouchToPositionMs(session.anchorFraction, session.windowStartMs, session.windowEndMs)
        )

        // Near start edge: window clamps to [0, 600_000] while anchorFraction preserves exact playhead
        val edgeSession = controller.tryEnterZoomSession(
            upwardDp = 40f,
            initialRawX = 200f,
            currentPositionMs = 150_000L,
            preScrubPositionMs = 60_000L,
            durationMs = longDurationMs,
            highlights = listOf(h1)
        )!!
        assertEquals(0L, edgeSession.windowStartMs)
        assertEquals(600_000L, edgeSession.windowEndMs)
        assertEquals(150_000L, edgeSession.positionMs)
        assertEquals(0.25, edgeSession.anchorFraction, 1e-9)
    }

    @Test
    fun `updateZoomSession maps horizontal drag within window, clamps bounds, and reverses immediately without dead-zone`() {
        val longDurationMs = 15_300_000L // 4h15m
        // Window is [6_900_000, 7_500_000] (600_000ms), initial position 7_200_000ms -> anchorFraction = 0.5
        val initial = controller.tryEnterZoomSession(
            upwardDp = 40f,
            initialRawX = 500f,
            currentPositionMs = 7_200_000L,
            preScrubPositionMs = 1_000_000L,
            durationMs = longDurationMs,
            highlights = emptyList()
        )!!

        // Drag +200px across 1000px strip -> fraction 0.5 + 0.2 = 0.7 -> 6_900_000 + 420_000 = 7_320_000
        val moveRight = controller.updateZoomSession(
            session = initial,
            rawX = 700f,
            upwardDp = 45f,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = emptyList()
        )
        assertFalse(moveRight.tierChanged)
        assertFalse(moveRight.shouldTriggerHaptic)
        assertEquals(7_320_000L, moveRight.session.positionMs)
        assertEquals(6_900_000L, moveRight.session.windowStartMs)
        assertEquals(7_500_000L, moveRight.session.windowEndMs)

        // Overshoot past right edge: rawX = 1400f -> delta = +900px from 500f -> unclamped = 1.4 -> clamped = 1.0
        // Re-anchors at anchorFraction = 1.0, anchorRawX = 1400f
        val overshootRight = controller.updateZoomSession(
            session = moveRight.session,
            rawX = 1400f,
            upwardDp = 45f,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = emptyList()
        )
        assertEquals(7_500_000L, overshootRight.session.positionMs)
        assertEquals(1.0, overshootRight.session.anchorFraction, 1e-9)
        assertEquals(1400f, overshootRight.session.anchorRawX, 1e-6f)
        // Window did not auto-pan
        assertEquals(6_900_000L, overshootRight.session.windowStartMs)
        assertEquals(7_500_000L, overshootRight.session.windowEndMs)

        // Reverse immediately by -100px (1400 -> 1300) -> fraction = 0.9 -> 7_440_000 (no dead zone!)
        val reverseFromRight = controller.updateZoomSession(
            session = overshootRight.session,
            rawX = 1300f,
            upwardDp = 45f,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = emptyList()
        )
        assertEquals(7_440_000L, reverseFromRight.session.positionMs)

        // Overshoot past left edge: rawX = 0f -> fraction < 0 -> clamped 0.0 -> 6_900_000, re-anchored at 0f / 0.0
        val overshootLeft = controller.updateZoomSession(
            session = reverseFromRight.session,
            rawX = 0f,
            upwardDp = 45f,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = emptyList()
        )
        assertEquals(6_900_000L, overshootLeft.session.positionMs)
        assertEquals(0.0, overshootLeft.session.anchorFraction, 1e-9)
        assertEquals(0f, overshootLeft.session.anchorRawX, 1e-6f)

        // Reverse immediately by +100px (0 -> 100) -> fraction = 0.1 -> 6_960_000
        val reverseFromLeft = controller.updateZoomSession(
            session = overshootLeft.session,
            rawX = 100f,
            upwardDp = 45f,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = emptyList()
        )
        assertEquals(6_960_000L, reverseFromLeft.session.positionMs)
    }

    @Test
    fun `updateZoomSession switches between 10m and 2m tiers with hysteresis, zero playhead jump, locked mode, and haptics`() {
        val longDurationMs = 15_300_000L // 4h15m
        // Start at 7_200_000ms (2:00:00) in TenMinutes
        val entry = controller.tryEnterZoomSession(
            upwardDp = 40f,
            initialRawX = 500f,
            currentPositionMs = 7_200_000L,
            preScrubPositionMs = 1_000_000L,
            durationMs = longDurationMs,
            highlights = emptyList()
        )!!

        // Drag right by +100px across 1000px strip -> fraction 0.6 -> 7_260_000ms, upwardDp = 95.9f (still TenMinutes)
        val justBelowFine = controller.updateZoomSession(
            session = entry,
            rawX = 600f,
            upwardDp = 95.9f,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = emptyList()
        )
        assertEquals(HighlightTimelineController.ZoomSpan.TenMinutes, justBelowFine.session.span)
        assertFalse(justBelowFine.tierChanged)
        assertFalse(justBelowFine.shouldTriggerHaptic)
        assertEquals(7_260_000L, justBelowFine.session.positionMs)

        // Cross >= 96dp -> switches to TwoMinutes centered on 7_260_000 -> [7_200_000, 7_320_000]
        // Zero playhead jump: position stays 7_260_000ms and anchor re-anchors at rawX=600f, fraction=0.5
        val enterFine = controller.updateZoomSession(
            session = justBelowFine.session,
            rawX = 600f,
            upwardDp = HighlightTimelineController.ZOOM_FINE_UPWARD_DP,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = emptyList()
        )
        assertEquals(HighlightTimelineController.ZoomSpan.TwoMinutes, enterFine.session.span)
        assertTrue(enterFine.tierChanged)
        assertTrue(enterFine.shouldTriggerHaptic)
        assertEquals(7_260_000L, enterFine.session.positionMs)
        assertEquals(7_200_000L, enterFine.session.windowStartMs)
        assertEquals(7_320_000L, enterFine.session.windowEndMs)
        assertEquals(600f, enterFine.session.anchorRawX, 1e-6f)
        assertEquals(0.5, enterFine.session.anchorFraction, 1e-9)

        // Move horizontally in 2m (+250px = +0.25 of 120_000ms = +30_000ms -> 7_290_000ms) while in hysteresis band [76dp, 96dp)
        val inHysteresis = controller.updateZoomSession(
            session = enterFine.session,
            rawX = 850f,
            upwardDp = HighlightTimelineController.ZOOM_COARSE_RETURN_UPWARD_DP, // 76.0dp stays in 2m
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = emptyList()
        )
        assertEquals(HighlightTimelineController.ZoomSpan.TwoMinutes, inHysteresis.session.span)
        assertFalse(inHysteresis.tierChanged)
        assertFalse(inHysteresis.shouldTriggerHaptic)
        assertEquals(7_290_000L, inHysteresis.session.positionMs)

        // Drop below 76dp (e.g. 75.9dp) -> returns to TenMinutes centered on 7_290_000 -> [6_990_000, 7_590_000], zero jump
        val returnToCoarse = controller.updateZoomSession(
            session = inHysteresis.session,
            rawX = 850f,
            upwardDp = 75.9f,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = emptyList()
        )
        assertEquals(HighlightTimelineController.ZoomSpan.TenMinutes, returnToCoarse.session.span)
        assertTrue(returnToCoarse.tierChanged)
        assertTrue(returnToCoarse.shouldTriggerHaptic)
        assertEquals(7_290_000L, returnToCoarse.session.positionMs)
        assertEquals(6_990_000L, returnToCoarse.session.windowStartMs)
        assertEquals(7_590_000L, returnToCoarse.session.windowEndMs)
        assertEquals(850f, returnToCoarse.session.anchorRawX, 1e-6f)
        assertEquals(0.5, returnToCoarse.session.anchorFraction, 1e-9)

        // Dragging below 36dp (even negative upwardDp) stays locked in TenMinutes Zoom Strip
        val lockedBelowEntry = controller.updateZoomSession(
            session = returnToCoarse.session,
            rawX = 950f,
            upwardDp = -10f,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = emptyList()
        )
        assertEquals(HighlightTimelineController.ZoomSpan.TenMinutes, lockedBelowEntry.session.span)
        assertFalse(lockedBelowEntry.tierChanged)
        assertEquals(7_350_000L, lockedBelowEntry.session.positionMs)
    }

    @Test
    fun `updateZoomSession triggers highlight boundary haptics and finish or cancel resolve final positions`() {
        val longDurationMs = 15_300_000L
        val h1 = HighlightSegment(1, 7_250_000L, 7_350_000L, 0.9f, 0.8f)
        val h2 = HighlightSegment(2, 7_360_000L, 7_420_000L, 0.95f, 0.85f)
        val highlights = listOf(h1, h2)

        val entry = controller.tryEnterZoomSession(
            upwardDp = 40f,
            initialRawX = 500f,
            currentPositionMs = 7_200_000L,
            preScrubPositionMs = 1_234_567L,
            durationMs = longDurationMs,
            highlights = highlights
        )!!
        assertNull(entry.activeHighlight)

        // Enter h1: 7_200_000 + 0.1 * 600_000 = 7_260_000 -> inside h1 -> haptic true
        val enterH1 = controller.updateZoomSession(
            session = entry,
            rawX = 600f,
            upwardDp = 45f,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = highlights
        )
        assertEquals(h1, enterH1.session.activeHighlight)
        assertFalse(enterH1.tierChanged)
        assertTrue(enterH1.shouldTriggerHaptic)

        // Stay in h1: 7_320_000 -> no haptic
        val stayH1 = controller.updateZoomSession(
            session = enterH1.session,
            rawX = 700f,
            upwardDp = 45f,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = highlights
        )
        assertEquals(h1, stayH1.session.activeHighlight)
        assertFalse(stayH1.shouldTriggerHaptic)

        // Jump into h2: 7_380_000 -> haptic true
        val enterH2 = controller.updateZoomSession(
            session = stayH1.session,
            rawX = 800f,
            upwardDp = 45f,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = highlights
        )
        assertEquals(h2, enterH2.session.activeHighlight)
        assertTrue(enterH2.shouldTriggerHaptic)

        // Finish commits active position; cancel restores preScrubPositionMs
        assertEquals(7_380_000L, controller.finishZoomSession(enterH2.session))
        assertEquals(1_234_567L, controller.cancelZoomSession(enterH2.session))

        // Edge-clamped tier switch near start of track preserves exact playhead and handles non-finite inputs safely
        val nearStart = controller.tryEnterZoomSession(
            upwardDp = 40f,
            initialRawX = 300f,
            currentPositionMs = 45_000L,
            preScrubPositionMs = 10_000L,
            durationMs = longDurationMs,
            highlights = highlights
        )!!
        val fineNearStart = controller.updateZoomSession(
            session = nearStart,
            rawX = Float.NaN,
            upwardDp = HighlightTimelineController.ZOOM_FINE_UPWARD_DP,
            stripWidthPx = 1000f,
            durationMs = longDurationMs,
            highlights = highlights
        )
        assertEquals(HighlightTimelineController.ZoomSpan.TwoMinutes, fineNearStart.session.span)
        assertEquals(0L, fineNearStart.session.windowStartMs)
        assertEquals(120_000L, fineNearStart.session.windowEndMs)
        assertEquals(45_000L, fineNearStart.session.positionMs)
        assertEquals(45_000.0 / 120_000.0, fineNearStart.session.anchorFraction, 1e-9)
    }

    @Test
    fun `buildZoomStrip over explicit ZoomWindow stays 1-to-1 with session window even if duration ticks mid-gesture`() {
        val initialDurationMs = 1_200_000L // 20m
        val tickedDurationMs = 1_230_000L // VBR duration ticks +30s mid-gesture
        val buckets = FloatArray(123) { index ->
            // 10s buckets; mark [600_000, 700_000) -> buckets 60..69 high energy
            if (index in 60 until 70) 0.9f else 0.25f
        }
        val profile = EnergyProfile(
            durationMs = initialDurationMs,
            bucketDurationMs = 10_000L,
            rmsBuckets = buckets,
            isRefined = true
        )
        val highlights = listOf(
            HighlightSegment(1, 600_000L, 700_000L, 0.9f, 0.8f)
        )

        // Edge-clamped 10m session near end of 20m track -> [600_000, 1_200_000]
        val session = controller.tryEnterZoomSession(
            upwardDp = 40f,
            initialRawX = 500f,
            currentPositionMs = 1_050_000L,
            preScrubPositionMs = 300_000L,
            durationMs = initialDurationMs,
            highlights = highlights
        )!!
        assertEquals(600_000L, session.windowStartMs)
        assertEquals(1_200_000L, session.windowEndMs)

        // Rendering with explicit ZoomWindow keeps [600_000, 1_200_000] exact even when durationMs ticks
        val strip = controller.buildZoomStrip(
            window = HighlightTimelineController.ZoomWindow(session.windowStartMs, session.windowEndMs),
            positionMs = session.positionMs,
            durationMs = tickedDurationMs,
            span = session.span,
            profile = profile,
            highlights = highlights,
            barCount = 6
        )

        assertEquals(600_000L, strip.windowStartMs)
        assertEquals(1_200_000L, strip.windowEndMs)
        assertEquals(0.75, strip.playheadFraction, 1e-9)
        assertTrue(strip.barHighlights[0]) // [600_000, 700_000)
        assertFalse(strip.barHighlights[1])
        assertEquals(0.9f, strip.barHeights[0], 1e-6f)
        assertEquals(0.25f, strip.barHeights[1], 1e-6f)
    }
}
