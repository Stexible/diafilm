package ru.diafilm.app.catalog

data class Film(
    val id: String,
    val title: String,
    val detailUrl: String,
    val coverUrl: String? = null,
    val studio: String? = null,
    val year: Int? = null,
    val color: String? = null,
    val imageType: String? = null,
    val frameCount: Int? = null,
    val author: String? = null,
    val artist: String? = null,
    val categoryTags: Set<String> = emptySet(),
    val hasAudio: Boolean = false
)

data class FilmFrame(
    val index: Int,
    val imageUrl: String,
    val audioUrl: String? = null,
    val durationMs: Long? = null
)

data class FilmDetails(
    val film: Film,
    val frames: List<FilmFrame>,
    val description: String? = null
)

/** One page of a category listing, including site pagination info. */
data class CategoryPage(
    val films: List<Film>,
    val page: Int,
    val totalPages: Int
)