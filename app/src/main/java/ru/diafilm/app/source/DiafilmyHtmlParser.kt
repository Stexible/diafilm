package ru.diafilm.app.source

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import ru.diafilm.app.catalog.CategoryPage
import ru.diafilm.app.catalog.Film
import ru.diafilm.app.catalog.FilmDetails
import ru.diafilm.app.catalog.FilmFrame
import java.net.URI
import java.util.LinkedHashMap
import java.util.LinkedHashSet

/**
 * Parser for diafilmy.su HTML (verified against live pages on 2026-12-04).
 *
 * - Catalog: `base.php`, one table (`#tablesorter`), 17 columns per row.
 * - Category: `#dle-content .news` cards with `h3.btl > a` and a cover `<img>`.
 * - Film page: title in `#news-title`, metadata in `.diafulltable`,
 *   frames in `.cycle-slideshow` (fallback: images inside `.fullstory`).
 * - Audio: URL of the per-frame MP3 is stored in the frame image `alt` attribute.
 *
 * Search pages (`index.php?do=search`) are disallowed by robots.txt and are
 * intentionally not parsed here; search runs over the cached catalog instead.
 */
object DiafilmyHtmlParser {
    private const val BASE = "https://diafilmy.su/"

    private val imageExt = Regex("""(?i)\.(jpe?g|png|webp|gif)(?:[?#].*)?$""")
    private val filmPath = Regex("""(?i)^/\d+-[^/]+\.html(?:[?#].*)?$""")
    private val knownCategories = setOf(
        "Сказки", "Мультфильмы", "Стихи и басни", "Повести и рассказы",
        "Образовательные и учебные", "Исторические и документальные",
        "Диафильмы на других языках", "Диафильмы студии DEFA", "Озвученные диафильмы"
    )
    private val audioUrlInText = Regex(
        """(?i)(https?://[^\s"'<>]+\.(?:mp3|m4a|ogg|wav)(?:\?[^\s"'<>]*)?|/[^\s"'<>]+\.(?:mp3|m4a|ogg|wav)(?:\?[^\s"'<>]*)?)"""
    )

    /** Parse the full catalog from `base.php`. */
    fun parseCatalog(html: String): List<Film> {
        val doc = Jsoup.parse(html, BASE)
        val table = doc.selectFirst("table#tablesorter") ?: doc.selectFirst("table") ?: return emptyList()
        return table.select("tbody tr").mapNotNull { row ->
            val tds = row.select("td")
            if (tds.size < 17) return@mapNotNull null
            val titleAnchor = tds[1].selectFirst("a[href]") ?: return@mapNotNull null
            val href = absolute(BASE, titleAnchor.attr("href"))
            val title = titleAnchor.text().trim()
            if (title.isBlank()) return@mapNotNull null
            Film(
                id = idFromUrl(href),
                title = title,
                detailUrl = href,
                coverUrl = null, // base.php rows have no cover image
                studio = tds[2].text().trim().ifBlank { null },
                year = tds[3].text().trim().toIntOrNull(),
                color = tds[4].text().trim().ifBlank { null },
                imageType = tds[5].text().trim().ifBlank { null },
                frameCount = tds[6].text().trim().toIntOrNull(),
                author = tds[9].text().trim().ifBlank { null },
                artist = tds[10].text().trim().ifBlank { null },
                categoryTags = emptySet(), // categories are not present in base.php
                hasAudio = false           // unknown from the catalog table
            )
        }
    }

    /** Parse a category page (`/diafilmy/<slug>/` and `/page/N/`). */
    fun parseCategoryPage(html: String, pageUrl: String, page: Int = 1): CategoryPage {
        val doc = Jsoup.parse(html, pageUrl)
        val blocks = doc.select("#dle-content .news").ifEmpty { doc.select(".shortstory") }
        val seen = LinkedHashSet<String>()
        val films = blocks.mapNotNull { block ->
            val titleAnchor = block.selectFirst("h3.btl a[href]")
                ?: block.selectFirst("h2 a[href]")
                ?: block.selectFirst("h3 a[href]")
                ?: return@mapNotNull null
            val href = absolute(pageUrl, titleAnchor.attr("href"))
            if (!isFilmUrl(href) || !seen.add(href)) return@mapNotNull null
            val title = titleAnchor.text().trim()
            if (title.isBlank()) return@mapNotNull null

            val coverUrl = block.select("img[src]")
                .firstOrNull { img ->
                    val src = img.attr("src")
                    imageExt.containsMatchIn(src) && !src.contains("/templates/")
                }
                ?.attr("src")
                ?.let { absolute(pageUrl, it) }

            val tags = block.select(".news3 a[href], .shortstory p a[href]")
                .filter { a ->
                    a.attr("href").contains("/diafilmy/") || a.text().trim() in knownCategories
                }
                .map { it.text().trim() }
                .filter { it.isNotEmpty() }
                .toCollection(LinkedHashSet())

            Film(
                id = idFromUrl(href),
                title = title,
                detailUrl = href,
                coverUrl = coverUrl,
                categoryTags = tags,
                hasAudio = tags.any { it.equals("Озвученные диафильмы", ignoreCase = true) }
            )
        }
        return CategoryPage(films = films, page = page, totalPages = parseTotalPages(doc, page))
    }

    /**
     * Extracts the last page number from links like `/diafilmy/skazki/page/65/`.
     * The current page is rendered as a number inside a `<span>` instead of an
     * `<a>`, so the requested page participates as well. Without it the last
     * page would report the previous page as the total (e.g. 303/302).
     * Returns the requested page when no pagination is present.
     */
    private fun parseTotalPages(doc: Document, page: Int): Int {
        val pages = doc.select(".navigation a[href], .navigation span").mapNotNull { node ->
            val href = node.attr("href")
            if (href.isNotBlank()) {
                Regex("""/page/(\d+)/?""").find(href)?.groupValues?.get(1)?.toIntOrNull()
            } else {
                node.text().trim().toIntOrNull()
            }
        }
        return maxOf(page, pages.maxOrNull() ?: 1).coerceAtLeast(1)
    }

    /** Parse a film detail page. */
    fun parseFilmPage(html: String, pageUrl: String): FilmDetails {
        val doc = Jsoup.parse(html, pageUrl)

        val frames = findFrameImages(doc).mapIndexed { index, img ->
            val imageUrl = absolute(pageUrl, imageSource(img)!!)
            val audioUrl = sequenceOf(
                img.attr("alt"),
                img.attr("title"),
                img.attr("data-audio"),
                img.parent()?.attr("href").orEmpty()
            ).mapNotNull { extractAudioUrl(it, pageUrl) }.firstOrNull()

            FilmFrame(index = index + 1, imageUrl = imageUrl, audioUrl = audioUrl)
        }

        val metadata = parseMetadata(doc)
        val categoryTags = metadata["Категория"]
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toCollection(LinkedHashSet())
            ?: emptySet()

        val film = Film(
            id = idFromUrl(pageUrl),
            title = parseTitle(doc),
            detailUrl = pageUrl,
            coverUrl = coverFromMeta(doc) ?: frames.firstOrNull()?.imageUrl,
            studio = metadata["Студия"],
            year = metadata["Год выпуска"]?.toIntOrNull(),
            color = metadata["Цветность"],
            imageType = metadata["Вид диафильма"],
            frameCount = metadata["Кадров"]?.toIntOrNull() ?: frames.size,
            author = metadata["Автор"],
            artist = metadata["Художник"],
            categoryTags = categoryTags,
            hasAudio = frames.any { it.audioUrl != null }
        )

        return FilmDetails(
            film = film,
            frames = frames,
            description = doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim()?.ifBlank { null }
        )
    }

    private fun parseTitle(doc: Document): String {
        doc.selectFirst("#news-title")?.text()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        doc.selectFirst("h3.btl")?.text()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return doc.title()
            .removePrefix("Смотреть диафильм")
            .substringBefore('|')
            .substringBefore('»')
            .trim()
    }

    /**
     * Frames live inside `.cycle-slideshow`. The fallback keeps only content
     * images and drops template icons (sound on/off, like, etc.).
     */
    private fun findFrameImages(doc: Document): List<Element> {
        val scope = doc.selectFirst(".cycle-slideshow") ?: findContentContainer(doc)
        return scope.select("img[src], img[data-src], img[data-original]").filter { img ->
            val src = imageSource(img) ?: return@filter false
            imageExt.containsMatchIn(src) && !src.contains("/templates/") && !src.startsWith("data:")
        }
    }

    private fun findContentContainer(doc: Document): Element {
        val selectors = listOf(".fullstory", ".full-story", ".post-content", ".news", "article", "#dle-content")
        return selectors.asSequence()
            .mapNotNull { doc.selectFirst(it) }
            .firstOrNull { it.select("img[src], img[data-src], img[data-original]").size >= 2 }
            ?: doc.body()
    }

    private fun imageSource(img: Element): String? =
        sequenceOf(img.attr("data-original"), img.attr("data-src"), img.attr("src"))
            .firstOrNull { it.isNotBlank() && !it.startsWith("data:") }

    /**
     * Reads `Label: value` pairs from `.diafulltable`, e.g.
     * `<b>Студия:</b> <a>Диафильм</a><br />`.
     */
    private fun parseMetadata(doc: Document): Map<String, String> {
        val container = doc.selectFirst(".diafulltable")
            ?: doc.selectFirst(".fullstory")
            ?: return emptyMap()
        val result = LinkedHashMap<String, String>()

        container.select("b").forEach { labelNode ->
            val label = labelNode.text().trim().removeSuffix(":").trim()
            if (label.isEmpty()) return@forEach

            val value = StringBuilder()
            var node = labelNode.nextSibling()
            while (node != null) {
                if (node is Element && (node.tagName() == "b" || node.tagName() == "br")) break
                value.append(
                    when (node) {
                        is TextNode -> node.text()
                        is Element -> node.text()
                        else -> ""
                    }
                )
                node = node.nextSibling()
            }
            val text = value.toString().replace('\u00a0', ' ').trim()
            if (text.isNotEmpty() && label !in result) result[label] = text
        }
        return result
    }

    private fun coverFromMeta(doc: Document): String? =
        doc.selectFirst("meta[property=og:image]")?.attr("content")?.trim()?.ifBlank { null }

    private fun idFromUrl(url: String): String {
        val path = try {
            URI(url).path
        } catch (_: Exception) {
            url
        }
        return path.substringAfterLast('/').substringBefore('-')
    }

    private fun isFilmUrl(url: String): Boolean = try {
        filmPath.matches(URI(url).rawPath ?: "")
    } catch (_: Exception) {
        false
    }

    private fun extractAudioUrl(raw: String, pageUrl: String): String? {
        val match = audioUrlInText.find(raw)?.value ?: return null
        return absolute(pageUrl, match)
    }

    private fun absolute(base: String, value: String): String = try {
        URI(base).resolve(value).toString()
    } catch (_: Exception) {
        value
    }
}
