package com.mardous.booming.ui.component.views

import androidx.annotation.ColorInt
import com.kyant.m3color.hct.Hct
import com.mardous.booming.core.model.player.PlayerColorScheme
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Resolved color tokens used by [WaveformSeekBarView], [WaveformSliderContainer],
 * and [WaveformZoomPopup].
 */
data class WaveformColorPalette(
    @param:ColorInt val surfaceColor: Int,
    @param:ColorInt val surfaceContainerColor: Int,
    @param:ColorInt val onSurfaceColor: Int,
    @param:ColorInt val onSurfaceVariantColor: Int,
    @param:ColorInt val emphasisColor: Int,
    @param:ColorInt val highlightAccentColor: Int
) {
    @get:ColorInt
    val normalUnplayedColor: Int
        get() = WaveformColorResolver.withAlpha(onSurfaceColor, NORMAL_UNPLAYED_ALPHA)

    @ColorInt
    fun normalPlayedColor(hasHighlights: Boolean): Int {
        return if (hasHighlights) {
            WaveformColorResolver.withAlpha(onSurfaceColor, NORMAL_PLAYED_WITH_HIGHLIGHTS_ALPHA)
        } else {
            emphasisColor
        }
    }

    @get:ColorInt
    val highlightUnplayedColor: Int
        get() = WaveformColorResolver.withAlpha(highlightAccentColor, HIGHLIGHT_UNPLAYED_ALPHA)

    @get:ColorInt
    val highlightPlayedColor: Int
        get() = WaveformColorResolver.withAlpha(highlightAccentColor, 1f)

    companion object {
        const val NORMAL_UNPLAYED_ALPHA = 0.26f
        const val NORMAL_PLAYED_WITH_HIGHLIGHTS_ALPHA = 0.82f
        const val HIGHLIGHT_UNPLAYED_ALPHA = 0.82f
    }
}

/**
 * Pure-Kotlin HCT + WCAG contrast resolver for waveform normal and Highlight Segment colors.
 */
object WaveformColorResolver {

    const val MIN_HIGHLIGHT_CONTRAST_RATIO = 3.8
    private const val PREFERRED_HIGHLIGHT_CONTRAST_RATIO = 4.5
    private const val DEFAULT_DARK_SURFACE = 0xFF141218.toInt()
    private const val DEFAULT_DARK_CONTAINER = 0xFF211F26.toInt()
    private const val DEFAULT_LIGHT_SURFACE = 0xFFFEF7FF.toInt()
    private const val DEFAULT_LIGHT_CONTAINER = 0xFFECE6F0.toInt()
    private const val DEFAULT_ON_DARK = 0xFFF5EFF7.toInt()
    private const val DEFAULT_ON_LIGHT = 0xFF1D1B20.toInt()
    private const val FALLBACK_ACCENT_HUE_DARK = 42.0
    private const val FALLBACK_ACCENT_HUE_LIGHT = 30.0
    private const val TRANSPARENT = 0

    fun resolve(
        scheme: PlayerColorScheme,
        @ColorInt tintColor: Int = TRANSPARENT,
        @ColorInt fallbackSurfaceColor: Int = TRANSPARENT,
        @ColorInt fallbackOnSurfaceColor: Int = TRANSPARENT
    ): WaveformColorPalette {
        val hasScheme = scheme != PlayerColorScheme.Unspecified &&
            alpha(scheme.onSurfaceColor) > 0 &&
            alpha(scheme.surfaceColor) > 0

        val surfaceColor: Int
        val surfaceContainerColor: Int
        val onSurfaceColor: Int
        val onSurfaceVariantColor: Int
        val emphasisColor: Int

        if (hasScheme) {
            surfaceColor = opaque(scheme.surfaceColor)
            val isDarkSurface = relativeLuminance(surfaceColor) < 0.35
            surfaceContainerColor = if (alpha(scheme.surfaceContainerColor) > 0) {
                opaque(scheme.surfaceContainerColor)
            } else {
                if (isDarkSurface) DEFAULT_DARK_CONTAINER else DEFAULT_LIGHT_CONTAINER
            }
            onSurfaceColor = opaque(scheme.onSurfaceColor)
            onSurfaceVariantColor = if (alpha(scheme.onSurfaceVariantColor) > 0) {
                scheme.onSurfaceVariantColor
            } else {
                withAlpha(onSurfaceColor, 0.65f)
            }
            val schemeEmphasis = if (scheme.mode == PlayerColorScheme.Mode.VibrantColor) {
                onSurfaceColor
            } else {
                if (alpha(scheme.primaryColor) > 0) opaque(scheme.primaryColor) else onSurfaceColor
            }
            emphasisColor = if (alpha(tintColor) > 0) opaque(tintColor) else schemeEmphasis
        } else {
            val effectiveTint = if (alpha(tintColor) > 0) opaque(tintColor) else TRANSPARENT
            val resolvedSurface = when {
                alpha(fallbackSurfaceColor) > 0 -> opaque(fallbackSurfaceColor)
                effectiveTint != TRANSPARENT && relativeLuminance(effectiveTint) >= 0.35 -> DEFAULT_DARK_SURFACE
                effectiveTint != TRANSPARENT -> DEFAULT_LIGHT_SURFACE
                else -> DEFAULT_DARK_SURFACE
            }
            val isDarkSurface = relativeLuminance(resolvedSurface) < 0.35
            surfaceColor = resolvedSurface
            surfaceContainerColor = if (isDarkSurface) DEFAULT_DARK_CONTAINER else DEFAULT_LIGHT_CONTAINER
            onSurfaceColor = when {
                alpha(fallbackOnSurfaceColor) > 0 -> opaque(fallbackOnSurfaceColor)
                effectiveTint != TRANSPARENT &&
                    contrastRatio(effectiveTint, surfaceColor) >= MIN_HIGHLIGHT_CONTRAST_RATIO -> effectiveTint
                isDarkSurface -> DEFAULT_ON_DARK
                else -> DEFAULT_ON_LIGHT
            }
            onSurfaceVariantColor = withAlpha(onSurfaceColor, 0.68f)
            emphasisColor = if (effectiveTint != TRANSPARENT) effectiveTint else onSurfaceColor
        }

        val highlightAccent = deriveHighlightAccentColor(
            surfaceColor = surfaceColor,
            onSurfaceColor = onSurfaceColor,
            seedAccentColor = emphasisColor
        )

        return WaveformColorPalette(
            surfaceColor = surfaceColor,
            surfaceContainerColor = surfaceContainerColor,
            onSurfaceColor = onSurfaceColor,
            onSurfaceVariantColor = onSurfaceVariantColor,
            emphasisColor = emphasisColor,
            highlightAccentColor = highlightAccent
        )
    }

    /**
     * Derives a high-chroma, WCAG-accessible (>= 3.8 contrast against [surfaceColor]) highlight
     * accent color that remains perceptually distinct from [onSurfaceColor].
     */
    @ColorInt
    fun deriveHighlightAccentColor(
        @ColorInt surfaceColor: Int,
        @ColorInt onSurfaceColor: Int,
        @ColorInt seedAccentColor: Int
    ): Int {
        val opaqueSurface = opaque(surfaceColor)
        val opaqueOnSurface = opaque(onSurfaceColor)
        val opaqueSeed = if (alpha(seedAccentColor) > 0) opaque(seedAccentColor) else opaqueOnSurface

        val surfaceLuminance = relativeLuminance(opaqueSurface)
        val isDarkSurface = surfaceLuminance < 0.35
        val surfaceHct = Hct.fromInt(opaqueSurface)
        val onSurfaceHct = Hct.fromInt(opaqueOnSurface)
        val seedHct = Hct.fromInt(opaqueSeed)

        var targetHue = when {
            seedHct.chroma >= 24.0 -> seedHct.hue
            surfaceHct.chroma >= 20.0 -> (surfaceHct.hue + 145.0) % 360.0
            isDarkSurface -> FALLBACK_ACCENT_HUE_DARK
            else -> FALLBACK_ACCENT_HUE_LIGHT
        }

        // Keep highlight bars clearly separable from normal played bars (onSurfaceColor @ 82%).
        if (onSurfaceHct.chroma >= 18.0 && hueDistanceDegrees(targetHue, onSurfaceHct.hue) < 32.0) {
            targetHue = (onSurfaceHct.hue + 56.0) % 360.0
        }

        val targetChroma = max(seedHct.chroma, 56.0).coerceIn(52.0, 84.0)
        var candidate = solveContrastCandidate(
            hue = targetHue,
            chroma = targetChroma,
            surfaceColor = opaqueSurface,
            isDarkSurface = isDarkSurface
        )

        // Verify perceptual separation from onSurfaceColor; if too close, rotate hue further.
        if (colorDistance(candidate, opaqueOnSurface) < 0.22) {
            val rotatedHue = if (seedHct.chroma < 24.0) {
                if (isDarkSurface) FALLBACK_ACCENT_HUE_DARK else FALLBACK_ACCENT_HUE_LIGHT
            } else {
                (targetHue + 120.0) % 360.0
            }
            val rotated = solveContrastCandidate(
                hue = rotatedHue,
                chroma = targetChroma,
                surfaceColor = opaqueSurface,
                isDarkSurface = isDarkSurface
            )
            if (colorDistance(rotated, opaqueOnSurface) > colorDistance(candidate, opaqueOnSurface)) {
                candidate = rotated
            }
        }

        return opaque(candidate)
    }

    private fun solveContrastCandidate(
        hue: Double,
        chroma: Double,
        @ColorInt surfaceColor: Int,
        isDarkSurface: Boolean
    ): Int {
        // Try desired high chroma first, then gracefully reduce chroma only if needed to satisfy >= 3.8 contrast.
        val chromaSteps = doubleArrayOf(chroma, chroma * 0.8, chroma * 0.55, 24.0, 0.0)
        var bestColor = if (isDarkSurface) DEFAULT_ON_DARK else DEFAULT_ON_LIGHT
        var bestContrast = contrastRatio(bestColor, surfaceColor)

        for (stepChroma in chromaSteps) {
            val preferredTones = if (isDarkSurface) {
                doubleArrayOf(76.0, 80.0, 84.0, 88.0, 92.0, 96.0, 99.0)
            } else {
                doubleArrayOf(46.0, 42.0, 38.0, 34.0, 28.0, 22.0, 14.0, 6.0)
            }
            var preferredHit: Int? = null
            var minHit: Int? = null

            for (tone in preferredTones) {
                val color = Hct.from(hue, stepChroma, tone).toInt()
                val ratio = contrastRatio(color, surfaceColor)
                if (ratio > bestContrast) {
                    bestContrast = ratio
                    bestColor = color
                }
                if (ratio >= MIN_HIGHLIGHT_CONTRAST_RATIO && minHit == null) {
                    minHit = color
                }
                if (ratio >= PREFERRED_HIGHLIGHT_CONTRAST_RATIO && preferredHit == null) {
                    preferredHit = color
                    break
                }
            }

            if (preferredHit != null) return preferredHit
            if (minHit != null) return minHit
        }

        // Also check opposite lightness direction for mid-gray surfaces (e.g. #808080 where dark has higher contrast than light).
        val oppositeTones = if (isDarkSurface) {
            doubleArrayOf(20.0, 12.0, 6.0, 1.0)
        } else {
            doubleArrayOf(86.0, 92.0, 97.0, 99.0)
        }
        for (tone in oppositeTones) {
            val color = Hct.from(hue, chroma * 0.75, tone).toInt()
            val ratio = contrastRatio(color, surfaceColor)
            if (ratio >= MIN_HIGHLIGHT_CONTRAST_RATIO) {
                return color
            }
            if (ratio > bestContrast) {
                bestContrast = ratio
                bestColor = color
            }
        }

        return bestColor
    }

    fun contrastRatio(@ColorInt foreground: Int, @ColorInt background: Int): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun relativeLuminance(@ColorInt color: Int): Double {
        val r = linearizeChannel(((color ushr 16) and 0xFF) / 255.0)
        val g = linearizeChannel(((color ushr 8) and 0xFF) / 255.0)
        val b = linearizeChannel((color and 0xFF) / 255.0)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    @ColorInt
    fun withAlpha(@ColorInt color: Int, alpha: Float): Int {
        val clamped = (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return (clamped shl 24) or (color and 0x00FFFFFF)
    }

    private fun linearizeChannel(channel: Double): Double {
        return if (channel <= 0.03928) {
            channel / 12.92
        } else {
            ((channel + 0.055) / 1.055).pow(2.4)
        }
    }

    private fun hueDistanceDegrees(a: Double, b: Double): Double {
        val diff = abs(a - b) % 360.0
        return if (diff > 180.0) 360.0 - diff else diff
    }

    private fun colorDistance(@ColorInt a: Int, @ColorInt b: Int): Double {
        val dr = (((a ushr 16) and 0xFF) - ((b ushr 16) and 0xFF)) / 255.0
        val dg = (((a ushr 8) and 0xFF) - ((b ushr 8) and 0xFF)) / 255.0
        val db = ((a and 0xFF) - (b and 0xFF)) / 255.0
        return kotlin.math.sqrt(0.299 * dr * dr + 0.587 * dg * dg + 0.114 * db * db)
    }

    private fun alpha(@ColorInt color: Int): Int = (color ushr 24) and 0xFF

    @ColorInt
    private fun opaque(@ColorInt color: Int): Int = color or (0xFF shl 24)
}
