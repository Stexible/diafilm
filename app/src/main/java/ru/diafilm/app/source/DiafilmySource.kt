package ru.diafilm.app.source

import ru.diafilm.app.catalog.CategoryPage
import ru.diafilm.app.catalog.CatalogSearch
import ru.diafilm.app.catalog.Film
import ru.diafilm.app.catalog.FilmDetails

/**
 * Network boundary for diafilmy.su. UI code must depend on this interface, not
 * on site HTML.
 *
 * robots.txt disallows `*do=search`, so [search] is served from the cached
 * catalogue and never sends a query to the site.
 */
interface DiafilmySource {
    /** Full catalogue from `base.php`. Fetched on first launch, then manual refresh. */
    suspend fun loadFullCatalog(force: Boolean = false): List<Film>

    /** Search over the cached catalogue. Page 1 is the first page. */
    suspend fun search(query: String, page: Int = 1): List<Film>

    /** Films in a category. [categoryUrl] is a full URL, e.g. https://diafilmy.su/diafilmy/skazki/ */
    suspend fun filmsInCategory(categoryUrl: String, page: Int = 1): CategoryPage

    /** Film details and frames. Per-frame audio URL comes from the image `alt` attribute. */
    suspend fun loadFilm(detailUrl: String): FilmDetails
}
