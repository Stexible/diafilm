package ru.diafilm.app.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.diafilm.app.catalog.CatalogSearch
import java.nio.charset.StandardCharsets

class DiafilmyHtmlParserTest {

    private fun readFixture(name: String): String {
        val stream = javaClass.classLoader?.getResourceAsStream("fixtures/$name")
        assertNotNull("Fixture not found on test classpath: fixtures/$name", stream)
        return stream!!.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
    }

    @Test
    fun parseCatalog_readsAllRowsAndFields() {
        val html = readFixture("catalog_base_php.html")
        val films = DiafilmyHtmlParser.parseCatalog(html)

        assertEquals(6351, films.size)

        val first = films[0]
        assertEquals("5", first.id)
        assertEquals("Горшок каши", first.title)
        assertEquals("https://diafilmy.su/5-gorshok-kashi.html", first.detailUrl)
        assertEquals("Диафильм", first.studio)
        assertEquals(1968, first.year)
        assertEquals("Цветной", first.color)
        assertEquals("Рисованный", first.imageType)
        assertEquals(30, first.frameCount)
        assertEquals("бр. Гримм", first.author)
        assertEquals("Калаушин Б.", first.artist)
        assertNull("base.php rows have no covers", first.coverUrl)
    }

    @Test
    fun searchCatalog_findsFilmsLocally() {
        val films = DiafilmyHtmlParser.parseCatalog(readFixture("catalog_base_php.html"))

        val gorshok = CatalogSearch.search(films, "горшок")
        assertEquals(2, gorshok.size)
        assertEquals("5", gorshok[0].id)
        assertEquals("6902", gorshok[1].id)

        val byAuthor = CatalogSearch.search(films, "гримм")
        assertTrue("Author search should find the Grimm films", byAuthor.any { it.id == "5" })

        assertTrue("Empty query returns nothing", CatalogSearch.search(films, "   ").isEmpty())
    }

    @Test
    fun searchAll_returnsEveryMatchWithoutPaging() {
        val films = DiafilmyHtmlParser.parseCatalog(readFixture("catalog_base_php.html"))

        val paged = CatalogSearch.search(films, "а")
        val all = CatalogSearch.searchAll(films, "а")

        assertEquals(CatalogSearch.DEFAULT_PAGE_SIZE, paged.size)
        assertTrue("searchAll must return more than one page", all.size > paged.size)
        assertEquals(paged, all.take(CatalogSearch.DEFAULT_PAGE_SIZE))
        assertTrue("searchAll keeps every match", all.size == films.count {
            CatalogSearch.normalize(
                listOfNotNull(it.title, it.author, it.artist, it.studio, it.year?.toString())
                    .joinToString(" ")
            ).contains("а")
        })
    }

    @Test
    fun parseFilmPage_regularFilmWithoutAudio() {
        val details = DiafilmyHtmlParser.parseFilmPage(
            readFixture("film_5_gorshok_kashi.html"),
            "https://diafilmy.su/5-gorshok-kashi.html"
        )

        assertEquals("5", details.film.id)
        assertEquals("Горшок каши", details.film.title)
        assertEquals("Диафильм", details.film.studio)
        assertEquals(1968, details.film.year)
        assertEquals("Цветной", details.film.color)
        assertEquals("Рисованный", details.film.imageType)
        assertEquals("бр. Гримм", details.film.author)
        assertEquals("Калаушин Б.", details.film.artist)

        // Metadata says 30 numbered frames; the slideshow also has 4 title cards (00a–00d).
        assertEquals(30, details.film.frameCount)
        assertEquals(34, details.frames.size)

        assertFalse(details.film.hasAudio)
        details.frames.forEach { frame ->
            assertNull("Regular film should have no audio", frame.audioUrl)
            assertTrue(frame.imageUrl.startsWith("https://diafilmy.su/"))
        }

        assertEquals(
            "https://diafilmy.su/uploads/posts/2020-07/1594731101_00a.jpg",
            details.frames.first().imageUrl
        )
        assertEquals(
            "https://diafilmy.su/uploads/posts/2020-07/1594731163_30.jpg",
            details.frames.last().imageUrl
        )

        // Cover comes from og:image (the site's chosen cover), not necessarily frame 1.
        assertEquals(
            "https://diafilmy.su/uploads/posts/2020-07/1594731125_01.jpg",
            details.film.coverUrl
        )
        assertEquals(details.film.coverUrl, details.frames[4].imageUrl)

        assertEquals(setOf("Сказки"), details.film.categoryTags)
        assertNotNull(details.description)
    }

    @Test
    fun parseFilmPage_voicedFilmReadsAudioFromAlt() {
        val details = DiafilmyHtmlParser.parseFilmPage(
            readFixture("film_7411_chudodejnoe_kolechko.html"),
            "https://diafilmy.su/7411-chudodejnoe-kolechko.html"
        )

        assertEquals("7411", details.film.id)
        assertEquals("Чудодейное колечко", details.film.title)
        assertEquals(49, details.film.frameCount)
        assertEquals(54, details.frames.size)
        assertTrue(details.film.hasAudio)

        // Slides 1–5 are title/technical frames without sound.
        for (i in 0..4) {
            assertNull("Frame ${i + 1} should have no audio", details.frames[i].audioUrl)
        }

        assertEquals(
            "https://diafilmy.su/uploads/files/2021-01/1611850276_01.mp3",
            details.frames[5].audioUrl
        )
        assertEquals(
            "https://diafilmy.su/uploads/files/2021-01/1611850270_02.mp3",
            details.frames[6].audioUrl
        )
        assertEquals(
            "https://diafilmy.su/uploads/files/2021-01/1611850259_48.mp3",
            details.frames[52].audioUrl
        )
        assertNull("Slide 54 has no audio", details.frames[53].audioUrl)

        assertEquals(48, details.frames.count { it.audioUrl != null })
        assertEquals(setOf("Сказки", "Озвученные диафильмы"), details.film.categoryTags)
        assertEquals("Диафильм", details.film.studio)
        assertEquals(1971, details.film.year)
        assertEquals("Цветной", details.film.color)
        assertEquals("Рисованный", details.film.imageType)
        assertEquals("Русская народная сказка", details.film.author)
        assertEquals("Багин П.", details.film.artist)
    }

    @Test
    fun parseCategoryPage_readsCardsAndTags() {
        val page = DiafilmyHtmlParser.parseCategoryPage(
            readFixture("category_skazki_page1.html"),
            "https://diafilmy.su/diafilmy/skazki/"
        )
        val films = page.films

        assertEquals(21, films.size)
        assertEquals(1, page.page)
        assertEquals(65, page.totalPages)

        val first = films[0]
        assertEquals("8111", first.id)
        assertEquals("Царевич и ковёр. Часть 1", first.title)
        assertEquals("https://diafilmy.su/8111-carevich-i-kover-chast-1.html", first.detailUrl)
        assertEquals(
            "https://diafilmy.su/uploads/posts/2022-02/1644601303_pict-ck-03.jpg",
            first.coverUrl
        )
        assertEquals(setOf("Сказки"), first.categoryTags)
        assertFalse(first.hasAudio)
    }

    @Test
    fun parseCategoryPage_lastPageKeepsItsNumberAsTotal() {
        val page = DiafilmyHtmlParser.parseCategoryPage(
            readFixture("category_all_page303.html"),
            "https://diafilmy.su/diafilmy/page/303/",
            page = 303
        )

        assertEquals(303, page.page)
        assertEquals(303, page.totalPages)
        assertEquals(9, page.films.size)
        assertEquals("31", page.films.first().id)
        assertEquals("Царь Несмеян. Часть 1", page.films.first().title)
    }

    @Test
    fun parseCategoryPage_marksVoicedFilms() {
        val page = DiafilmyHtmlParser.parseCategoryPage(
            readFixture("category_voiced_page1.html"),
            "https://diafilmy.su/diafilmy/diafilmy_sound/"
        )
        val films = page.films

        assertEquals(18, films.size)
        assertEquals(1, page.totalPages)
        assertTrue(films.all { it.hasAudio })

        val first = films[0]
        assertEquals("7411", first.id)
        assertEquals("Чудодейное колечко", first.title)
        assertEquals(
            setOf("Сказки", "Озвученные диафильмы"),
            first.categoryTags
        )
        assertEquals(
            "https://diafilmy.su/uploads/posts/2020-12/1607781275_chudodejnoe-kolechko-06.jpg",
            first.coverUrl
        )
    }
}
