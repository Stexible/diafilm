package ru.diafilm.app.source

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.diafilm.app.catalog.Film
import ru.diafilm.app.catalog.FilmDetails
import ru.diafilm.app.catalog.FilmFrame
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

/**
 * Regression coverage for film caching:
 * - every fully downloaded film is listed;
 * - a film cancelled before completion is not listed and is removed from disk;
 * - a complete manifest can be reopened without the network;
 * - staged loading downloads the first five frames first.
 */
class FilmCacheTest {

    @Test
    fun cachesMultipleFilmsAndListsEachOne() = runBlocking {
        TestHttpServer().use { server ->
            val root = Files.createTempDirectory("film-cache-test").toFile()
            val cache = FilmCache(root, Dispatchers.Unconfined)
            try {
                val base = "http://127.0.0.1:${server.port}"
                val first = film(base, "one")
                val second = film(base, "two")

                cache.getOrCache(first, cacheAudio = true, onProgress = {})
                cache.getOrCache(second, cacheAudio = true, onProgress = {})

                val cached = cache.listCached()
                assertEquals(2, cached.size)
                assertEquals(
                    setOf(first.film.detailUrl, second.film.detailUrl),
                    cached.map { it.detailUrl }.toSet()
                )
                assertTrue("Cached size must be positive", cache.totalSizeBytes() > 0L)
            } finally {
                root.deleteRecursively()
            }
        }
    }

    @Test
    fun downloadsStagedRemainingFramesToCompletion() = runBlocking {
        TestHttpServer().use { server ->
            val root = Files.createTempDirectory("film-cache-staged-test").toFile()
            val cache = FilmCache(root, Dispatchers.Unconfined)
            try {
                val base = "http://127.0.0.1:${server.port}"
                val details = film(base, "staged", frameCount = 9)

                val firstFrames = CompletableDeferred<Unit>()
                var completed = false
                val session = cache.startSession(
                    details = details,
                    cacheAudio = false,
                    persistOnComplete = true,
                    onProgress = {},
                    onFirstFramesReady = { firstFrames.complete(Unit) },
                    onComplete = { completed = true }
                )
                firstFrames.await()

                // Before the 2nd -> 3rd frame transition only the first five
                // frames may exist; the film is not in the cache yet.
                val entry = cache.listCached()
                assertTrue("Partial film must not be listed", entry.isEmpty())

                session.requestRemaining()
                val cached = session.awaitCompletion()
                assertNotNull("The film must complete", cached)
                assertEquals(9, cached!!.frames.size)
                assertTrue(completed)
                assertEquals(1, cache.listCached().size)
            } finally {
                root.deleteRecursively()
            }
        }
    }

    @Test
    fun cancelledDownloadLeavesNoCacheEntryAndDeletesFiles() = runBlocking {
        TestHttpServer(delayMs = 40).use { server ->
            val root = Files.createTempDirectory("film-cache-cancel-test").toFile()
            val cache = FilmCache(root, Dispatchers.Unconfined)
            try {
                val base = "http://127.0.0.1:${server.port}"
                val details = film(base, "partial", frameCount = 12)
                val firstFrames = CompletableDeferred<Unit>()
                val session = cache.startSession(
                    details = details,
                    cacheAudio = false,
                    persistOnComplete = true,
                    onProgress = {},
                    onFirstFramesReady = { firstFrames.complete(Unit) },
                    onComplete = {}
                )
                firstFrames.await()

                val dirs = root.listFiles()?.filter { it.isDirectory }.orEmpty()
                assertTrue("The partial download should have files on disk", dirs.isNotEmpty())
                assertFalse(
                    "A partial download must not have a manifest",
                    dirs.any { File(it, "manifest.json").isFile }
                )
                assertTrue("Partial film must not be listed", cache.listCached().isEmpty())

                session.close()

                val deadline = System.currentTimeMillis() + 5_000
                while (System.currentTimeMillis() < deadline) {
                    if (cache.listCached().isEmpty() && root.listFiles()?.isEmpty() != false) break
                    delay(25)
                }
                assertTrue("Cancelled film must not be listed", cache.listCached().isEmpty())
                assertTrue(
                    "Cancelled film directory must be deleted",
                    root.listFiles().isNullOrEmpty()
                )
            } finally {
                root.deleteRecursively()
            }
        }
    }

    @Test
    fun completeCacheCanBeOpenedWithoutNetwork() = runBlocking {
        TestHttpServer().use { server ->
            val root = Files.createTempDirectory("film-cache-offline-test").toFile()
            val cache = FilmCache(root, Dispatchers.Unconfined)
            try {
                val base = "http://127.0.0.1:${server.port}"
                val details = film(base, "offline", frameCount = 4)
                cache.getOrCache(details, cacheAudio = true, onProgress = {})

                // A fresh instance simulates a process restart with no memory.
                val reopened = FilmCache(root, Dispatchers.Unconfined)
                val cached = reopened.cachedDetails(details.film.detailUrl)
                assertNotNull("Complete cache must be readable offline", cached)
                cached!!
                assertEquals(4, cached.frames.size)
                assertTrue(cached.frames.all { it.imageUrl.startsWith("file:") })
                assertTrue(cached.frames.all { it.audioUrl?.startsWith("file:") == true })
                assertTrue(cached.film.coverUrl?.startsWith("file:") == true)
                assertEquals(1, reopened.listCached().size)
            } finally {
                root.deleteRecursively()
            }
        }
    }

    @Test
    fun incompleteManifestIsHiddenFromList() = runBlocking {
        val root = Files.createTempDirectory("film-cache-incomplete-test").toFile()
        try {
            val dir = File(root, "legacy").apply { mkdirs() }
            File(dir, "manifest.json").writeText(
                """{"detailUrl":"https://example.test/x.html","title":"X","complete":false,"frames":[]}"""
            )
            val cache = FilmCache(root, Dispatchers.Unconfined)
            assertTrue("Incomplete manifests must not be listed", cache.listCached().isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun exportContainsManifestFramesAndAudio() = runBlocking {
        TestHttpServer().use { server ->
            val root = Files.createTempDirectory("film-cache-export-test").toFile()
            val cache = FilmCache(root, Dispatchers.Unconfined)
            try {
                val base = "http://127.0.0.1:${server.port}"
                val details = film(base, "export")
                cache.getOrCache(details, cacheAudio = true, onProgress = {})

                val output = ByteArrayOutputStream()
                val result = cache.exportToZip(details.film.detailUrl, output)
                assertTrue("Export failed: ${result.exceptionOrNull()}", result.isSuccess)

                val names = ZipInputStream(ByteArrayInputStream(output.toByteArray())).use { zip ->
                    generateSequence { zip.nextEntry }.map { it.name }.toList()
                }
                assertTrue(names.contains("manifest.json"))
                assertTrue(names.any { it.startsWith("frames/") })
                assertTrue(names.any { it.startsWith("audio/") })
            } finally {
                root.deleteRecursively()
            }
        }
    }

    private fun film(base: String, id: String, frameCount: Int = 3): FilmDetails {
        val film = Film(
            id = id,
            title = "Film $id",
            detailUrl = "$base/$id.html",
            coverUrl = "$base/$id-cover.jpg"
        )
        val frames = (1..frameCount).map { index ->
            FilmFrame(
                index = index,
                imageUrl = "$base/$id-frame-$index.jpg",
                audioUrl = "$base/$id-audio-$index.mp3"
            )
        }
        return FilmDetails(film = film, frames = frames)
    }

    /** Minimal HTTP/1.1 server: answers every request with a tiny 200 body. */
    private class TestHttpServer(private val delayMs: Long = 0) : Closeable {
        private val socket = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        val port: Int = socket.localPort
        private val worker = thread(isDaemon = true, name = "film-cache-test-http") {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true, name = "film-cache-test-http-conn") {
                    client.use { connection ->
                        runCatching {
                            // Drain request headers up to the blank line.
                            val input = connection.getInputStream()
                            var matched = 0
                            val terminator = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
                            while (matched < terminator.size) {
                                val byte = input.read()
                                if (byte < 0) break
                                matched = if (byte.toByte() == terminator[matched]) matched + 1 else 0
                            }
                            if (delayMs > 0L) Thread.sleep(delayMs)
                            val payload = "test-bytes".toByteArray()
                            val output = connection.getOutputStream()
                            val headers = "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: application/octet-stream\r\n" +
                                "Content-Length: ${payload.size}\r\n" +
                                "Connection: close\r\n\r\n"
                            output.write(headers.toByteArray(Charsets.US_ASCII))
                            output.write(payload)
                            output.flush()
                        }
                    }
                }
            }
        }

        override fun close() {
            runCatching { socket.close() }
            worker.join(1_000)
        }
    }
}
