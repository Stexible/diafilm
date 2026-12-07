package ru.diafilm.app.catalog

/**
 * Local search over the catalogue loaded from `base.php`.
 *
 * The site hides its own search endpoint behind `Disallow: *do=search` in
 * robots.txt, so the app searches the already-downloaded catalogue instead of
 * sending queries to diafilmy.su.
 */
object CatalogSearch {
    const val DEFAULT_PAGE_SIZE = 50

    private val whitespace = Regex("""\s+""")

    fun normalize(value: String): String =
        value.lowercase()
            .replace('ё', 'е')
            .replace('\u00a0', ' ')
            .replace(whitespace, " ")
            .trim()

    fun search(
        films: List<Film>,
        query: String,
        page: Int = 1,
        pageSize: Int = DEFAULT_PAGE_SIZE
    ): List<Film> {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isEmpty()) return emptyList()

        val terms = normalizedQuery.split(' ').filter { it.isNotEmpty() }
        val matches = films.filter { film ->
            val haystack = normalize(
                buildString {
                    append(film.title)
                    append(' ')
                    append(film.author.orEmpty())
                    append(' ')
                    append(film.artist.orEmpty())
                    append(' ')
                    append(film.studio.orEmpty())
                    append(' ')
                    append(film.year?.toString().orEmpty())
                    append(' ')
                    append(film.categoryTags.joinToString(" "))
                }
            )
            terms.all { haystack.contains(it) }
        }

        val from = ((page.coerceAtLeast(1) - 1).toLong() * pageSize)
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()
        if (from >= matches.size) return emptyList()
        val to = minOf(from.toLong() + pageSize.toLong(), matches.size.toLong()).toInt()
        return matches.subList(from, to).toList()
    }

    /**
     * Returns every match in the catalogue. Used where results must not be
     * split into pages (category search).
     */
    fun searchAll(films: List<Film>, query: String): List<Film> =
        search(films, query, page = 1, pageSize = Int.MAX_VALUE)
}
