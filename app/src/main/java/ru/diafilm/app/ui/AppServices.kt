package ru.diafilm.app.ui

import android.content.Context
import ru.diafilm.app.catalog.FavoritesStore
import ru.diafilm.app.source.DiafilmySource
import ru.diafilm.app.source.FilmCache
import ru.diafilm.app.source.HttpDiafilmySource

/**
 * Process-wide singletons. Survives configuration changes (rotation) so an
 * already-open film doesn't reload from network.
 */
object AppServices {
    @Volatile private var source: DiafilmySource? = null
    @Volatile private var filmCache: FilmCache? = null
    @Volatile private var favorites: FavoritesStore? = null

    fun source(context: Context): DiafilmySource =
        source ?: synchronized(this) {
            source ?: HttpDiafilmySource(
                context = context.applicationContext,
                cacheDir = context.applicationContext.cacheDir
            ).also { source = it }
        }

    fun filmCache(context: Context): FilmCache =
        filmCache ?: synchronized(this) {
            filmCache ?: FilmCache(context.applicationContext).also { filmCache = it }
        }

    fun favorites(context: Context): FavoritesStore =
        favorites ?: synchronized(this) {
            favorites ?: FavoritesStore(context.applicationContext).also { favorites = it }
        }
}
