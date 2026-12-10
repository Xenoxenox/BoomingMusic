package com.mardous.booming.ui.component.views

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.mardous.booming.core.model.audioprofile.AudioProfileState
import kotlin.math.pow

/**
 * Shared symmetric vertical rounded-bar renderer used by both [WaveformSeekBarView]
 * and the zoomed waveform inside [WaveformZoomPopup].
 */
internal class WaveformBarDrawer {

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val barRect = RectF()

    fun computeBarCount(
        usableWidthPx: Float,
        barWidthPx: Float,
        minGapPx: Float,
        minCount: Int,
        maxCount: Int
    ): Int {
        if (usableWidthPx <= barWidthPx) return minCount.coerceAtLeast(1)
        val step = (barWidthPx + minGapPx).coerceAtLeast(1f)
        val raw = ((usableWidthPx + minGapPx) / step).toInt()
        return raw.coerceIn(minCount, maxCount)
    }

    fun drawBars(
        canvas: Canvas,
        startX: Float,
        usableWidthPx: Float,
        centerY: Float,
        maxAllowedHeightPx: Float,
        barCount: Int,
        barWidthPx: Float,
        minDotHeightPx: Float,
        maxBarHeightPx: Float,
        highlightCapBonusPx: Float,
        barHeights: FloatArray,
        barHighlights: BooleanArray,
        hasHighlights: Boolean,
        playedFraction: Double,
        palette: WaveformColorPalette,
        isPlaceholder: Boolean,
        placeholderAlphaScale: Float = 1f
    ) {
        if (barCount <= 0 || usableWidthPx <= 0f) return

        val effectiveMaxHeight = maxBarHeightPx.coerceAtMost(maxAllowedHeightPx).coerceAtLeast(minDotHeightPx)
        val gapPx = if (barCount > 1) {
            ((usableWidthPx - barCount * barWidthPx) / (barCount - 1).toFloat()).coerceAtLeast(0.5f)
        } else {
            0f
        }
        val stepPx = barWidthPx + gapPx
        val cornerRadius = barWidthPx / 2f
        val clampedFraction = playedFraction.coerceIn(0.0, 1.0).toFloat()
        val playheadX = startX + usableWidthPx * clampedFraction

        val normalUnplayed = scaleAlpha(palette.normalUnplayedColor, if (isPlaceholder) placeholderAlphaScale else 1f)
        val normalPlayed = scaleAlpha(
            palette.normalPlayedColor(hasHighlights),
            if (isPlaceholder) placeholderAlphaScale else 1f
        )
        val highlightUnplayed = palette.highlightUnplayedColor
        val highlightPlayed = palette.highlightPlayedColor

        for (index in 0 until barCount) {
            val left = startX + index * stepPx
            val right = (left + barWidthPx).coerceAtMost(startX + usableWidthPx)
            val barWidth = (right - left).coerceAtLeast(1f)
            val barCenterX = (left + right) * 0.5f
            val isHighlight = !isPlaceholder && hasHighlights &&
                index < barHighlights.size && barHighlights[index]

            val norm = if (isPlaceholder || index >= barHeights.size) {
                0f
            } else {
                barHeights[index].coerceIn(0f, 1f).pow(0.85f)
            }
            var barHeight = minDotHeightPx + (effectiveMaxHeight - minDotHeightPx) * norm
            val isFullyPlayed = right <= playheadX
            val isFullyUnplayed = left >= playheadX
            val isPlayedCenter = barCenterX <= playheadX

            if (isHighlight && isPlayedCenter) {
                barHeight = (barHeight + highlightCapBonusPx).coerceAtMost(maxAllowedHeightPx)
            }

            val halfHeight = barHeight * 0.5f
            barRect.set(left, centerY - halfHeight, left + barWidth, centerY + halfHeight)

            val playedColor = if (isHighlight) highlightPlayed else normalPlayed
            val unplayedColor = if (isHighlight) highlightUnplayed else normalUnplayed

            when {
                isFullyPlayed -> {
                    barPaint.color = playedColor
                    canvas.drawRoundRect(barRect, cornerRadius, cornerRadius, barPaint)
                }
                isFullyUnplayed -> {
                    barPaint.color = unplayedColor
                    canvas.drawRoundRect(barRect, cornerRadius, cornerRadius, barPaint)
                }
                else -> {
                    // Straddling bar: clip left portion as played and right portion as unplayed
                    // while keeping rounded pill caps on both sides.
                    canvas.save()
                    canvas.clipRect(barRect.left, barRect.top - 1f, playheadX, barRect.bottom + 1f)
                    barPaint.color = playedColor
                    canvas.drawRoundRect(barRect, cornerRadius, cornerRadius, barPaint)
                    canvas.restore()

                    canvas.save()
                    canvas.clipRect(playheadX, barRect.top - 1f, barRect.right, barRect.bottom + 1f)
                    barPaint.color = unplayedColor
                    canvas.drawRoundRect(barRect, cornerRadius, cornerRadius, barPaint)
                    canvas.restore()
                }
            }
        }
    }

    private fun scaleAlpha(color: Int, scale: Float): Int {
        if (scale >= 0.999f) return color
        val alpha = ((color ushr 24) and 0xFF) / 255f
        return WaveformColorResolver.withAlpha(color, alpha * scale)
    }
}

internal fun resolveEffectiveDurationMs(
    durationMs: Long,
    audioProfileState: AudioProfileState
): Long {
    if (durationMs > 0L) return durationMs
    return (audioProfileState as? AudioProfileState.Ready)?.profile?.durationMs?.coerceAtLeast(0L) ?: 0L
}

internal val AudioProfileState.songIdOrNull: Long?
    get() = when (this) {
        AudioProfileState.Idle -> null
        is AudioProfileState.Loading -> songId
        is AudioProfileState.Ready -> songId
        is AudioProfileState.Unavailable -> songId
    }
