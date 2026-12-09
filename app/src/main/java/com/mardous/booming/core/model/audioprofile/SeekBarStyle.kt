package com.mardous.booming.core.model.audioprofile

import android.content.SharedPreferences

enum class SeekBarStyle(val preferenceValue: String) {
    Standard("standard"),
    Squiggly("squiggly"),
    Waveform("waveform");

    companion object {
        const val KEY_SEEK_BAR_STYLE = "seek_bar_style"
        const val KEY_LEGACY_SQUIGGLY_SEEK_BAR = "squiggly_seek_bar"

        fun fromPreferenceValue(rawValue: String?, legacySquiggly: Boolean): SeekBarStyle {
            val matched = rawValue?.trim()?.takeIf { it.isNotEmpty() }?.let { normalized ->
                entries.firstOrNull {
                    it.preferenceValue.equals(normalized, ignoreCase = true) ||
                        it.name.equals(normalized, ignoreCase = true)
                }
            }
            return matched ?: if (legacySquiggly) Squiggly else Standard
        }

        fun resolve(
            preferences: SharedPreferences,
            styleKey: String = KEY_SEEK_BAR_STYLE,
            legacyKey: String = KEY_LEGACY_SQUIGGLY_SEEK_BAR
        ): SeekBarStyle {
            val rawStyle = runCatching { preferences.getString(styleKey, null) }.getOrNull()
            val legacySquiggly = runCatching { preferences.getBoolean(legacyKey, false) }.getOrDefault(false)
            return fromPreferenceValue(rawStyle, legacySquiggly)
        }
    }
}
