package com.mardous.booming.core.model.audioprofile

sealed interface AudioProfileState {
    data object Idle : AudioProfileState
    data class Loading(val songId: Long) : AudioProfileState
    data class Ready(
        val songId: Long,
        val profile: EnergyProfile,
        val highlights: List<HighlightSegment>,
        val isRefining: Boolean
    ) : AudioProfileState
    data class Unavailable(val songId: Long) : AudioProfileState
}
