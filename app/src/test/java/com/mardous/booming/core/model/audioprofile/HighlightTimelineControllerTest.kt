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
    fun `nextHighlightTargetMs applies 3s Lead-in and advances from lead-in or active segment`() {
        val durationMs = 1_200_000L // 20m
        val highlights = listOf(
            HighlightSegment(1, 60_000L, 120_000L, 0.8f, 0.7f),
            HighlightSegment(2, 240_000L, 300_000L, 0.9f, 0.8f),
            HighlightSegment(3, 600_000L, 660_000L, 0.95f, 0.85f)
        )

        assertEquals(57_000L, controller.nextHighlightTargetMs(0L, durationMs, highlights))
        assertEquals(237_000L, controller.nextHighlightTargetMs(57_000L, durationMs, highlights))
        assertEquals(237_000L, controller.nextHighlightTargetMs(58_500L, durationMs, highlights))
        assertEquals(237_000L, controller.nextHighlightTargetMs(90_000L, durationMs, highlights))
        assertEquals(597_000L, controller.nextHighlightTargetMs(250_000L, durationMs, highlights))
        assertNull(controller.nextHighlightTargetMs(597_000L, durationMs, highlights))
        assertNull(controller.nextHighlightTargetMs(620_000L, durationMs, highlights))
        assertNull(controller.nextHighlightTargetMs(700_000L, durationMs, highlights))
    }

    @Test
    fun `previousHighlightTargetMs rewinds current segment past 2s, jumps prior otherwise, and clamps Lead-in to 0ms`() {
        val durationMs = 1_200_000L // 20m
        val highlights = listOf(
            HighlightSegment(1, 2_000L, 45_000L, 0.8f, 0.7f),
            HighlightSegment(2, 120_000L, 180_000L, 0.9f, 0.8f),
            HighlightSegment(3, 300_000L, 360_000L, 0.95f, 0.85f)
        )

        // Past startMs + 2s inside h2 -> rewind to h2 Lead-in
        assertEquals(117_000L, controller.previousHighlightTargetMs(122_001L, durationMs, highlights))
        // Within first 2s of h2 -> jump to h1 Lead-in (clamped to 0L)
        assertEquals(0L, controller.previousHighlightTargetMs(122_000L, durationMs, highlights))
        assertEquals(0L, controller.previousHighlightTargetMs(120_500L, durationMs, highlights))
        // Inside h2 Lead-in -> jump to h1 Lead-in
        assertEquals(0L, controller.previousHighlightTargetMs(117_500L, durationMs, highlights))
        // Between h2 and h3 -> jump to h2 Lead-in
        assertEquals(117_000L, controller.previousHighlightTargetMs(240_000L, durationMs, highlights))
        // Past h3 -> jump to h3 Lead-in
        assertEquals(297_000L, controller.previousHighlightTargetMs(400_000L, durationMs, highlights))
        // Within first 2s of h1 -> no earlier segment
        assertNull(controller.previousHighlightTargetMs(3_000L, durationMs, highlights))
        assertNull(controller.previousHighlightTargetMs(500L, durationMs, highlights))
    }

    @Test
    fun `highlight navigation returns null when below Long-Form Audio threshold`() {
        val shortDurationMs = 600_000L // 10m < 15m default
        val highlights = listOf(
            HighlightSegment(1, 60_000L, 120_000L, 0.8f, 0.7f),
            HighlightSegment(2, 240_000L, 300_000L, 0.9f, 0.8f)
        )

        assertNull(controller.nextHighlightTargetMs(0L, shortDurationMs, highlights))
        assertNull(controller.previousHighlightTargetMs(350_000L, shortDurationMs, highlights))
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
    fun `Zoom Strip clamps 2m 10m and 30m windows within track bounds on 8-hour track`() {
        val eightHoursMs = 28_800_000L

        assertEquals(120_000L, HighlightTimelineController.ZoomSpan.TwoMinutes.durationMs)
        assertEquals(600_000L, HighlightTimelineController.ZoomSpan.TenMinutes.durationMs)
        assertEquals(1_800_000L, HighlightTimelineController.ZoomSpan.ThirtyMinutes.durationMs)

        // Centered in middle of 8h track with 10m span -> [14_100_000, 14_700_000]
        val mid10m = controller.computeZoomWindow(
            centerMs = 14_400_000L,
            durationMs = eightHoursMs,
            span = HighlightTimelineController.ZoomSpan.TenMinutes
        )
        assertEquals(14_100_000L, mid10m.startMs)
        assertEquals(14_700_000L, mid10m.endMs)

        // Near start with 30m span -> clamped to [0, 1_800_000]
        val start30m = controller.computeZoomWindow(
            centerMs = 200_000L,
            durationMs = eightHoursMs,
            span = HighlightTimelineController.ZoomSpan.ThirtyMinutes
        )
        assertEquals(0L, start30m.startMs)
        assertEquals(1_800_000L, start30m.endMs)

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
}
