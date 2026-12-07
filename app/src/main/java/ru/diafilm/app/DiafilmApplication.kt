package ru.diafilm.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import ru.diafilm.app.source.buildHttpClient

/**
 * Coil loads covers and remote frames with its own OkHttp client. It must use
 * the same legacy-TLS client as the catalogue, otherwise images fail on
 * Android 5/6 (the system does not trust the Let's Encrypt root there).
 */
class DiafilmApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        val app = this
        return ImageLoader.Builder(app)
            .okHttpClient { buildHttpClient(app, timeoutSeconds = 30) }
            .build()
    }
}
