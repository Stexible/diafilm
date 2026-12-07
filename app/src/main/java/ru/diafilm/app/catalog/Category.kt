package ru.diafilm.app.catalog

/**
 * Categories from the site navigation, verified against live HTML on 2026-12-04
 * (`https://diafilmy.su/` and category fixtures). Counts are the numbers shown
 * next to the links in that navigation.
 *
 * [tag] is the value used in a film's "Категория" metadata (and in category
 * card tags). It sometimes differs from the navigation title, e.g. the
 * "Диафильмы на других языках" section tags films as "Другие языки".
 * "Все диафильмы" has no tag because it matches the whole catalogue.
 */
data class Category(
    val title: String,
    val url: String,
    val count: Int? = null,
    val tag: String? = title
)

object SiteCategories {
    val all: List<Category> = listOf(
        Category("Все диафильмы", "https://diafilmy.su/diafilmy/", 6356, tag = null),
        Category("Сказки", "https://diafilmy.su/diafilmy/skazki/", 1360),
        Category("Мультфильмы", "https://diafilmy.su/diafilmy/multfilmy/", 54),
        Category("Стихи и басни", "https://diafilmy.su/diafilmy/stihi_basni/", 349),
        Category("Повести и рассказы", "https://diafilmy.su/diafilmy/rasskazy/", 931),
        Category("Образовательные и учебные", "https://diafilmy.su/diafilmy/uchebnye/", 2255),
        Category("Исторические и документальные", "https://diafilmy.su/diafilmy/istoricheskie/", 1461),
        Category("Диафильмы на других языках", "https://diafilmy.su/diafilmy/drugie_yaziki/", 246, tag = "Другие языки"),
        Category("Озвученные диафильмы", "https://diafilmy.su/diafilmy/diafilmy_sound/", 18)
    )

    val voiced: Category = all.first { it.url.endsWith("/diafilmy_sound/") }
}
