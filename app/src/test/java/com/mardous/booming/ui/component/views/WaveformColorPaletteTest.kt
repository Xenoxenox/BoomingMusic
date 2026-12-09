package com.mardous.booming.ui.component.views

import com.mardous.booming.core.model.player.PlayerColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformColorPaletteTest {

    @Test
    fun `deriveHighlightAccentColor guarantees minimum WCAG contrast across all 5 color scheme modes`() {
        val schemes = listOf(
            // AppTheme (light)
            PlayerColorScheme(
                mode = PlayerColorScheme.Mode.AppTheme,
                appThemeToken = PlayerColorScheme.AppThemeToken.None,
                blurToken = PlayerColorScheme.BlurToken.None,
                surfaceColor = 0xFFFEF7FF.toInt(),
                surfaceContainerColor = 0xFFECE6F0.toInt(),
                primaryColor = 0xFF6750A4.toInt(),
                secondaryContainerColor = 0xFFE8DEF8.toInt(),
                onSurfaceColor = 0xFF1D1B20.toInt(),
                onSurfaceVariantColor = 0xFF49454F.toInt()
            ),
            // SimpleColor (monochrome white on dark)
            PlayerColorScheme(
                mode = PlayerColorScheme.Mode.SimpleColor,
                appThemeToken = PlayerColorScheme.AppThemeToken.None,
                blurToken = PlayerColorScheme.BlurToken.None,
                surfaceColor = 0xFF141218.toInt(),
                surfaceContainerColor = 0xFF211F26.toInt(),
                primaryColor = 0xFFFFFFFF.toInt(),
                secondaryContainerColor = 0xFF332D41.toInt(),
                onSurfaceColor = 0xFFF5EFF7.toInt(),
                onSurfaceVariantColor = 0xFFCAC4D0.toInt()
            ),
            // VibrantColor (primaryColor intentionally equals surfaceColor)
            PlayerColorScheme(
                mode = PlayerColorScheme.Mode.VibrantColor,
                appThemeToken = PlayerColorScheme.AppThemeToken.None,
                blurToken = PlayerColorScheme.BlurToken.None,
                surfaceColor = 0xFF5C1E26.toInt(),
                surfaceContainerColor = 0xFF8C4952.toInt(),
                primaryColor = 0xFF5C1E26.toInt(),
                secondaryContainerColor = 0xFF74323B.toInt(),
                onSurfaceColor = 0xFFFFECEE.toInt(),
                onSurfaceVariantColor = 0xFFE6C5C9.toInt()
            ),
            // MaterialYou (chromatic primary close to chromatic onSurface)
            PlayerColorScheme(
                mode = PlayerColorScheme.Mode.MaterialYou,
                appThemeToken = PlayerColorScheme.AppThemeToken.None,
                blurToken = PlayerColorScheme.BlurToken.None,
                surfaceColor = 0xFF0E1514.toInt(),
                surfaceContainerColor = 0xFF1A2120.toInt(),
                primaryColor = 0xFF80D5CE.toInt(),
                secondaryContainerColor = 0xFF2B4B48.toInt(),
                onSurfaceColor = 0xFF7AD2CB.toInt(),
                onSurfaceVariantColor = 0xFFB0CCC9.toInt()
            ),
            // Blur (mid-dark backdrop)
            PlayerColorScheme(
                mode = PlayerColorScheme.Mode.Blur,
                appThemeToken = PlayerColorScheme.AppThemeToken.None,
                blurToken = PlayerColorScheme.BlurToken(isBlur = true, blurRadius = 24f),
                surfaceColor = 0xFF24242A.toInt(),
                surfaceContainerColor = 0xFF303038.toInt(),
                primaryColor = 0xFFD0BCFF.toInt(),
                secondaryContainerColor = 0xFF4F378B.toInt(),
                onSurfaceColor = 0xFFE6E0E9.toInt(),
                onSurfaceVariantColor = 0xFFCAC4D0.toInt()
            )
        )

        for (scheme in schemes) {
            val palette = WaveformColorResolver.resolve(scheme)
            val contrast = WaveformColorResolver.contrastRatio(
                foreground = palette.highlightAccentColor,
                background = palette.surfaceColor
            )
            assertTrue(
                "Expected >= ${WaveformColorResolver.MIN_HIGHLIGHT_CONTRAST_RATIO} contrast for ${scheme.mode}, got $contrast",
                contrast >= WaveformColorResolver.MIN_HIGHLIGHT_CONTRAST_RATIO
            )
            assertNotEquals(
                "Highlight accent should stay distinct from onSurfaceColor in ${scheme.mode}",
                palette.onSurfaceColor,
                palette.highlightAccentColor
            )
            assertNotEquals(
                "Highlight accent should differ from normal played bar color in ${scheme.mode}",
                palette.normalPlayedColor(hasHighlights = true),
                palette.highlightPlayedColor
            )
        }
    }

    @Test
    fun `resolve falls back cleanly for Unspecified scheme with single-color tint`() {
        val lightTintOnDark = WaveformColorResolver.resolve(
            scheme = PlayerColorScheme.Unspecified,
            tintColor = 0xFFFFFFFF.toInt()
        )
        assertTrue(
            WaveformColorResolver.contrastRatio(
                lightTintOnDark.highlightAccentColor,
                lightTintOnDark.surfaceColor
            ) >= WaveformColorResolver.MIN_HIGHLIGHT_CONTRAST_RATIO
        )
        assertEquals(0xFFFFFFFF.toInt(), lightTintOnDark.normalPlayedColor(hasHighlights = false))

        val darkTintOnLight = WaveformColorResolver.resolve(
            scheme = PlayerColorScheme.Unspecified,
            tintColor = 0xFF1A1C1E.toInt()
        )
        assertTrue(
            WaveformColorResolver.contrastRatio(
                darkTintOnLight.highlightAccentColor,
                darkTintOnLight.surfaceColor
            ) >= WaveformColorResolver.MIN_HIGHLIGHT_CONTRAST_RATIO
        )
        assertEquals(0xFF1A1C1E.toInt(), darkTintOnLight.normalPlayedColor(hasHighlights = false))
    }

    @Test
    fun `highlight accent satisfies contrast even on extreme mid-gray surface`() {
        val midGraySurface = 0xFF808080.toInt()
        val accent = WaveformColorResolver.deriveHighlightAccentColor(
            surfaceColor = midGraySurface,
            onSurfaceColor = 0xFFFFFFFF.toInt(),
            seedAccentColor = 0xFF888888.toInt()
        )
        val contrast = WaveformColorResolver.contrastRatio(accent, midGraySurface)
        assertTrue(
            "Expected >= ${WaveformColorResolver.MIN_HIGHLIGHT_CONTRAST_RATIO} on mid-gray, got $contrast",
            contrast >= WaveformColorResolver.MIN_HIGHLIGHT_CONTRAST_RATIO
        )
    }
}
