package ru.diafilm.app.settings

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import ru.diafilm.app.viewer.DisplayMode

class SettingsStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun read(): AppSettings = AppSettings(
        theme = readEnum(KEY_THEME, AppTheme.DIAFILM),
        defaultDisplayMode = readEnum(KEY_DISPLAY_MODE, DisplayMode.FIT_4_3),
        showProgressBar = prefs.getBoolean(KEY_SHOW_PROGRESS, true),
        hideUiByDefault = prefs.getBoolean(KEY_HIDE_UI_BY_DEFAULT, false),
        language = readEnum(KEY_LANGUAGE, AppLanguage.RU),
        cacheOnOpen = prefs.getBoolean(KEY_CACHE_ON_OPEN, true),
        cacheAudio = prefs.getBoolean(KEY_CACHE_AUDIO, true),
        cacheLimitMb = prefs.getInt(KEY_CACHE_LIMIT_MB, 500),
        autoAdvance = prefs.getBoolean(KEY_AUTO_ADVANCE, false),
        frameDurationSec = prefs.getInt(KEY_FRAME_DURATION_SEC, 8).coerceIn(3, 60)
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_THEME, settings.theme.name)
            .putString(KEY_DISPLAY_MODE, settings.defaultDisplayMode.name)
            .putBoolean(KEY_SHOW_PROGRESS, settings.showProgressBar)
            .putBoolean(KEY_HIDE_UI_BY_DEFAULT, settings.hideUiByDefault)
            .putString(KEY_LANGUAGE, settings.language.name)
            .putBoolean(KEY_CACHE_ON_OPEN, settings.cacheOnOpen)
            .putBoolean(KEY_CACHE_AUDIO, settings.cacheAudio)
            .putInt(KEY_CACHE_LIMIT_MB, settings.cacheLimitMb)
            .putBoolean(KEY_AUTO_ADVANCE, settings.autoAdvance)
            .putInt(KEY_FRAME_DURATION_SEC, settings.frameDurationSec.coerceIn(3, 60))
            .apply()
    }

    private inline fun <reified T : Enum<T>> readEnum(key: String, default: T): T {
        val raw = prefs.getString(key, null) ?: return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }

    private companion object {
        const val PREFS_NAME = "app_settings"
        const val KEY_THEME = "theme"
        const val KEY_DISPLAY_MODE = "display_mode"
        const val KEY_SHOW_PROGRESS = "show_progress"
        const val KEY_HIDE_UI_BY_DEFAULT = "hide_ui_by_default"
        const val KEY_LANGUAGE = "language"
        const val KEY_CACHE_ON_OPEN = "cache_on_open"
        const val KEY_CACHE_AUDIO = "cache_audio"
        const val KEY_CACHE_LIMIT_MB = "cache_limit_mb"
        const val KEY_AUTO_ADVANCE = "auto_advance"
        const val KEY_FRAME_DURATION_SEC = "frame_duration_sec"
    }
}

data class ThemePalette(
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val accent: Color,
    val onBg: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color
)

fun AppTheme.palette(): ThemePalette = when (this) {
    AppTheme.DIAFILM -> ThemePalette(
        bg = Color(0xFF390E0E),
        surface = Color(0xFF4A1919),
        surfaceAlt = Color(0xFF5A2222),
        accent = Color(0xFFD8A15A),
        onBg = Color(0xFFF4E9DC),
        onSurface = Color(0xFFF4E9DC),
        onSurfaceMuted = Color(0xFFD8C7B4)
    )

    AppTheme.LIGHT -> ThemePalette(
        bg = Color(0xFFF6F2EC),
        surface = Color(0xFFFFFFFF),
        surfaceAlt = Color(0xFFEDE3D8),
        accent = Color(0xFF8A4B2A),
        onBg = Color(0xFF2B1E19),
        onSurface = Color(0xFF2B1E19),
        onSurfaceMuted = Color(0xFF5E4A40)
    )

    AppTheme.DARK -> ThemePalette(
        bg = Color(0xFF141414),
        surface = Color(0xFF1E1E1E),
        surfaceAlt = Color(0xFF2A2A2A),
        accent = Color(0xFFD0A060),
        onBg = Color(0xFFF0EAE4),
        onSurface = Color(0xFFF0EAE4),
        onSurfaceMuted = Color(0xFFB8ACA2)
    )

    AppTheme.VIBE -> ThemePalette(
        // Dark, almost opaque glass. The root paints a dark gradient behind it
        // and content is blurred while the drawer is open.
        bg = Color(0x00000000),
        surface = Color(0xF014141A),
        surfaceAlt = Color(0xFF23232C),
        accent = Color(0xFF8FC7FF),
        onBg = Color(0xFFF2F2F7),
        onSurface = Color(0xFFF2F2F7),
        onSurfaceMuted = Color(0xFFA8A8B3)
    )
}

/**
 * Dark projection-room gradient used behind the glass surfaces of the VIBE
 * theme. Returns null for opaque themes.
 */
fun AppTheme.glassBackgroundBrush(): Brush? = if (this == AppTheme.VIBE) {
    Brush.linearGradient(
        colors = listOf(
            Color(0xFF07070A),
            Color(0xFF15121C),
            Color(0xFF0B0F16)
        )
    )
} else {
    null
}

fun AppTheme.colorScheme(): ColorScheme {
    val p = palette()
    return when (this) {
        AppTheme.LIGHT -> lightColorScheme(
            primary = p.accent,
            onPrimary = Color.White,
            secondary = p.accent,
            background = p.bg,
            onBackground = p.onBg,
            surface = p.surface,
            onSurface = p.onSurface,
            surfaceVariant = p.surfaceAlt,
            onSurfaceVariant = p.onSurfaceMuted,
            outline = p.onSurfaceMuted
        )

        else -> darkColorScheme(
            primary = p.accent,
            onPrimary = if (this == AppTheme.VIBE) Color(0xFF06121F) else Color(0xFF1A0B05),
            secondary = p.accent,
            background = p.bg,
            onBackground = p.onBg,
            surface = p.surface,
            onSurface = p.onSurface,
            surfaceVariant = p.surfaceAlt,
            onSurfaceVariant = p.onSurfaceMuted,
            outline = p.onSurfaceMuted
        )
    }
}
