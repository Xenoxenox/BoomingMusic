package com.mardous.booming.core.model.audioprofile

enum class HighlightDetectionMode(val preferenceValue: String) {
    AsmrBinaural("asmr_binaural"),
    GeneralLoudness("general_loudness");

    companion object {
        fun fromPreferenceValue(rawValue: String?): HighlightDetectionMode {
            val normalized = rawValue?.trim()?.takeIf { it.isNotEmpty() } ?: return AsmrBinaural
            return entries.firstOrNull {
                it.preferenceValue.equals(normalized, ignoreCase = true) ||
                    it.name.equals(normalized, ignoreCase = true)
            } ?: AsmrBinaural
        }
    }
}
