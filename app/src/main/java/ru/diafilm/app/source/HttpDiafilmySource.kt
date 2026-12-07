package ru.diafilm.app.source

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.diafilm.app.catalog.CatalogSearch
import ru.diafilm.app.catalog.CategoryPage
import ru.diafilm.app.catalog.Film
import ru.diafilm.app.catalog.FilmDetails
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * HTTP-backed [DiafilmySource].
 *
 * Only pages allowed by robots.txt are fetched:
 * - `base.php` for the catalogue,
 * - `/diafilmy/<slug>/` and `/page/N/` for categories,
 * - `/N-slug.html` for film pages.
 *
 * Search is performed locally over the cached catalogue (`index.php?do=search`
 * is disallowed by robots.txt).
 */
class HttpDiafilmySource(
    context: Context? = null,
    private val client: OkHttpClient = buildHttpClient(context),
    /** Directory for the catalogue HTML cache; null disables disk caching. */
    private val cacheDir: File? = null,
    private val catalogCacheTtlMs: Long = TimeUnit.HOURS.toMillis(24)
) : DiafilmySource {

    private val baseUrl = "https://diafilmy.su/"

    @Volatile
    private var cachedCatalog: List<Film>? = null
    private val catalogLock = Any()

    override suspend fun loadFullCatalog(force: Boolean): List<Film> {
        if (!force) {
            cachedCatalog?.let { return it }
        }
        val films = withContext(Dispatchers.IO) {
            val cacheFile = catalogCacheFile()
            val cachedHtml = cacheFile
                ?.takeIf { it.isFile }
                ?.let { file -> runCatching { file.readText(Charsets.UTF_8) }.getOrNull() }

            // On first launch there is no cache, so fetch once. Afterwards the
            // cached catalogue is used until the user presses "Refresh".
            val cachedFilms = cachedHtml?.let { runCatching { DiafilmyHtmlParser.parseCatalog(it) }.getOrNull() }
                ?.takeIf { it.isNotEmpty() }
            if (!force && cachedFilms != null) {
                return@withContext cachedFilms
            }

            val html = runCatching {
                get(baseUrl + "base.php").also { writeCached(cacheFile, it) }
            }.getOrElse { networkError ->
                // If the network is unavailable, a stale catalogue is better than nothing.
                cachedHtml?.takeIf { it.isNotBlank() } ?: throw networkError
            }

            DiafilmyHtmlParser.parseCatalog(html)
        }
        return synchronized(catalogLock) {
            if (force || cachedCatalog == null) cachedCatalog = films
            cachedCatalog ?: films
        }
    }

    override suspend fun search(query: String, page: Int): List<Film> =
        CatalogSearch.search(loadFullCatalog(), query, page)

    private val detailsCache = mutableMapOf<String, FilmDetails>()

    override suspend fun filmsInCategory(categoryUrl: String, page: Int): CategoryPage =
        withContext(Dispatchers.IO) {
            val url = if (page <= 1) categoryUrl else categoryUrl.trimEnd('/') + "/page/$page/"
            DiafilmyHtmlParser.parseCategoryPage(get(url), url, page)
        }

    override suspend fun loadFilm(detailUrl: String): FilmDetails {
        synchronized(detailsCache) { detailsCache[detailUrl] }?.let { return it }
        val details = withContext(Dispatchers.IO) {
            val file = filmHtmlFile(detailUrl)
            val fresh = file?.takeIf {
                it.isFile && System.currentTimeMillis() - it.lastModified() < catalogCacheTtlMs
            }?.let { runCatching { it.readText(Charsets.UTF_8) }.getOrNull() }
            val html = fresh ?: runCatching {
                get(detailUrl).also { text -> writeCached(file, text) }
            }.getOrElse {
                file?.takeIf { it.isFile }?.let { runCatching { it.readText(Charsets.UTF_8) }.getOrNull() }
                    ?: throw it
            }
            DiafilmyHtmlParser.parseFilmPage(html, detailUrl)
        }
        synchronized(detailsCache) { detailsCache[detailUrl] = details }
        return details
    }

    private fun catalogCacheFile(): File? = cacheDir?.let { File(it, "catalog_base_php.html") }

    private fun filmHtmlFile(url: String): File? {
        val dir = cacheDir?.let { File(it, "film_pages") } ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$digest.html")
    }

    private fun writeCached(file: File?, text: String) {
        if (file == null) return
        runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(text, Charsets.UTF_8)
            if (!temp.renameTo(file)) {
                file.writeText(text, Charsets.UTF_8)
                temp.delete()
            }
        }
    }



    private fun get(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.7")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw DiafilmyException("diafilmy.su вернул HTTP ${response.code} для $url")
            }
            return response.body?.string()
                ?: throw DiafilmyException("Пустой ответ diafilmy.su для $url")
        }
    }

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"
    }
}

class DiafilmyException(message: String) : RuntimeException(message)
