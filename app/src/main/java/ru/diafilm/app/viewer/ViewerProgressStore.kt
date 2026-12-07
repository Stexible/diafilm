package ru.diafilm.app.viewer

import android.content.Context

/**
 * Minimal per-film playback state. Stored in SharedPreferences for now; the
 * Room-backed library will take over when favourites/history are implemented.
 *
 * Keyed by the film page URL so it stays stable across catalogue refreshes.
 */
class ViewerProgressStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun lastFrame(detailUrl: String): Int = prefs.getInt(frameKey(detailUrl), 0)

    fun saveLastFrame(detailUrl: String, frameIndex: Int) {
        if (frameIndex < 0) return
        prefs.edit().putInt(frameKey(detailUrl), frameIndex).apply()
    }

    fun displayMode(detailUrl: String, default: DisplayMode = DisplayMode.FIT_4_3): DisplayMode {
        val stored = prefs.getString(modeKey(detailUrl), null) ?: return default
        return runCatching { DisplayMode.valueOf(stored) }.getOrDefault(default)
    }

    fun saveDisplayMode(detailUrl: String, mode: DisplayMode) {
        prefs.edit().putString(modeKey(detailUrl), mode.name).apply()
    }

    private fun frameKey(detailUrl: String) = "frame:$detailUrl"

    private fun modeKey(detailUrl: String) = "mode:$detailUrl"

    private companion object {
        const val PREFS_NAME = "viewer_progress"
    }
}
