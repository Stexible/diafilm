package ru.diafilm.app.settings

import ru.diafilm.app.viewer.DisplayMode

/** Theme presets. DIAFILM is the default #390E0E palette. */
enum class AppTheme {
    DIAFILM,
    LIGHT,
    DARK,
    VIBE
}

/** Interface language selected in settings (not the system locale). */
enum class AppLanguage { RU, EN }

data class AppSettings(
    val theme: AppTheme = AppTheme.DIAFILM,
    val defaultDisplayMode: DisplayMode = DisplayMode.FIT_4_3,
    val showProgressBar: Boolean = true,
    val hideUiByDefault: Boolean = false,
    val language: AppLanguage = AppLanguage.RU,
    val cacheOnOpen: Boolean = true,
    val cacheAudio: Boolean = true,
    val cacheLimitMb: Int = 500,
    val autoAdvance: Boolean = false,
    val frameDurationSec: Int = 8
) {
    // Horizontal swipe direction is fixed (normal). Kept as a constant so
    // ViewerFrame keeps a single code path.
    val invertSwipe: Boolean get() = false
}
