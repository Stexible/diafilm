package ru.diafilm.app.source

import android.content.Context
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Builds the shared OkHttp client. Passing a context enables the legacy TLS
 * fallback for Android 5/6 (see [LegacyTls]); callers without a context (JVM
 * tests) get a plain client.
 */
internal fun buildHttpClient(
    context: Context? = null,
    timeoutSeconds: Long = 25
): OkHttpClient {
    val builder = OkHttpClient.Builder()
        .callTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .followRedirects(true)
    if (context != null) LegacyTls.configure(context, builder)
    return builder.build()
}
