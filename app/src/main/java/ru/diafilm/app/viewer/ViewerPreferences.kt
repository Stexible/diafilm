package ru.diafilm.app.viewer

data class ViewerPreferences(
    val hideControls: Boolean = false,
    val displayMode: DisplayMode = DisplayMode.FIT_4_3,
    val blurredSideBackground: Boolean = false,
    val autoAdvance: Boolean = false,
    val defaultSlideDurationSeconds: Int = 8,
    val keepScreenOn: Boolean = true
)
