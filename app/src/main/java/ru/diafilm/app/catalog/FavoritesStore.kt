package ru.diafilm.app.catalog

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Persists films marked as favourite. Values are site URLs + public metadata only. */
class FavoritesStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun all(): List<Film> = prefs.all.values
        .filterIsInstance<String>()
        .mapNotNull { raw -> runCatching { fromJson(JSONObject(raw)) }.getOrNull() }
        .sortedBy { it.title }

    fun contains(detailUrl: String): Boolean = prefs.contains(detailUrl)

    fun add(film: Film) {
        prefs.edit().putString(film.detailUrl, toJson(film).toString()).apply()
    }

    fun remove(detailUrl: String) {
        prefs.edit().remove(detailUrl).apply()
    }

    fun removeAll(detailUrls: Collection<String>) {
        if (detailUrls.isEmpty()) return
        prefs.edit().apply {
            detailUrls.forEach { remove(it) }
        }.apply()
    }

    fun toggle(film: Film): Boolean {
        val nowFavorite = !contains(film.detailUrl)
        if (nowFavorite) add(film) else remove(film.detailUrl)
        return nowFavorite
    }

    private fun toJson(film: Film): JSONObject = JSONObject().apply {
        put("id", film.id)
        put("title", film.title)
        put("detailUrl", film.detailUrl)
        putOpt("coverUrl", film.coverUrl)
        putOpt("studio", film.studio)
        putOpt("year", film.year)
        putOpt("color", film.color)
        putOpt("imageType", film.imageType)
        putOpt("frameCount", film.frameCount)
        putOpt("author", film.author)
        putOpt("artist", film.artist)
        put("categoryTags", JSONArray(film.categoryTags.toList()))
        put("hasAudio", film.hasAudio)
    }

    private fun fromJson(json: JSONObject): Film = Film(
        id = json.optString("id"),
        title = json.optString("title"),
        detailUrl = json.optString("detailUrl"),
        coverUrl = json.optString("coverUrl").takeIf { it.isNotEmpty() },
        studio = json.optString("studio").takeIf { it.isNotEmpty() },
        year = json.opt("year") as? Int,
        color = json.optString("color").takeIf { it.isNotEmpty() },
        imageType = json.optString("imageType").takeIf { it.isNotEmpty() },
        frameCount = json.opt("frameCount") as? Int,
        author = json.optString("author").takeIf { it.isNotEmpty() },
        artist = json.optString("artist").takeIf { it.isNotEmpty() },
        categoryTags = json.optJSONArray("categoryTags")?.let { array ->
            (0 until array.length()).mapNotNull { array.optString(it).takeIf { value -> value.isNotEmpty() } }.toSet()
        } ?: emptySet(),
        hasAudio = json.optBoolean("hasAudio")
    )

    private companion object {
        const val PREFS_NAME = "favorites"
    }
}
