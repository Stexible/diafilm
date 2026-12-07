package ru.diafilm.app.source

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import ru.diafilm.app.catalog.Film
import ru.diafilm.app.catalog.FilmDetails
import ru.diafilm.app.catalog.FilmFrame
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class CachedFilmInfo(
    val detailUrl: String,
    val title: String,
    val coverUrl: String?,
    val sizeBytes: Long,
    val frameCount: Int,
    val hasAudio: Boolean,
    val dir: File
)

/** Snapshot of a running cache session, used by the viewer progress bar. */
data class FilmCacheState(
    val downloadedFrames: Set<Int>,
    val totalFrames: Int,
    val complete: Boolean
)

/**
 * Per-film on-demand cache. Never crawls the catalogue.
 *
 * A film is written to disk only after **every** requested frame (and every
 * requested audio fragment) has been downloaded successfully. Opening a film
 * and leaving before that moment must not leave an entry in the cache.
 *
 * Loading is staged:
 * 1. the first [FIRST_FRAMES_READY] frames (and the cover) are fetched
 *    immediately so the viewer can open;
 * 2. the remaining frames start only when [Session.requestRemaining] is
 *    called (the viewer does that on the 2nd -> 3rd frame transition) and are
 *    fetched one frame at a time.
 */
class FilmCache internal constructor(
    private val root: File,
    private val callbackDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val client: OkHttpClient = buildHttpClient(timeoutSeconds = 45)
) {
    constructor(context: Context) : this(
        root = File(context.applicationContext.cacheDir, "films"),
        client = buildHttpClient(context.applicationContext, timeoutSeconds = 45)
    )

    private val memory = ConcurrentHashMap<String, FilmDetails>()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Returns a fully cached film (memory or manifest), never a partial one. */
    fun cachedDetails(detailUrl: String): FilmDetails? {
        memory[detailUrl]?.let { return it }
        val dir = dirFor(detailUrl) ?: return null
        val json = readManifestJson(dir) ?: return null
        val details = readCachedDetails(dir, json) ?: return null
        memory[detailUrl] = details
        return details
    }

    /**
     * Starts a staged download session. The session keeps running in its own
     * scope so it is not cancelled by recomposition; call [Session.close] when
     * the viewer is disposed.
     */
    fun startSession(
        details: FilmDetails,
        cacheAudio: Boolean,
        persistOnComplete: Boolean,
        onProgress: (FilmCacheState) -> Unit,
        onFirstFramesReady: (FilmDetails) -> Unit,
        onComplete: (FilmDetails) -> Unit
    ): Session {
        val session = Session(
            details = details,
            cacheAudio = cacheAudio,
            persistOnComplete = persistOnComplete,
            onProgress = onProgress,
            onFirstFramesReady = onFirstFramesReady,
            onComplete = onComplete
        )
        session.start()
        return session
    }

    /**
     * Downloads a whole film and returns the local copy. Kept for callers that
     * explicitly want an offline copy (and for tests).
     */
    suspend fun getOrCache(
        details: FilmDetails,
        cacheAudio: Boolean,
        onProgress: (Float) -> Unit
    ): FilmDetails = getOrCache(details, cacheAudio, onProgress, onFirstFramesReady = {})

    suspend fun getOrCache(
        details: FilmDetails,
        cacheAudio: Boolean,
        onProgress: (Float) -> Unit,
        onFirstFramesReady: (FilmDetails) -> Unit
    ): FilmDetails {
        cachedDetails(details.film.detailUrl)?.let {
            onProgress(1f)
            onFirstFramesReady(it)
            return it
        }

        val session = startSession(
            details = details,
            cacheAudio = cacheAudio,
            persistOnComplete = true,
            onProgress = { state ->
                val value = if (state.totalFrames <= 0) 0f
                else state.downloadedFrames.size.toFloat() / state.totalFrames
                onProgress(value)
            },
            onFirstFramesReady = onFirstFramesReady,
            onComplete = {}
        )
        session.requestRemaining()
        return try {
            val cached = session.awaitCompletion()
            session.close()
            cached ?: details
        } catch (e: CancellationException) {
            session.close()
            throw e
        }
    }

    fun listCached(): List<CachedFilmInfo> {
        if (!root.isDirectory) return emptyList()
        return root.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir ->
                val json = readManifestJson(dir) ?: return@mapNotNull null
                if (!json.optBoolean("complete", false)) return@mapNotNull null
                val details = readCachedDetails(dir, json) ?: return@mapNotNull null
                CachedFilmInfo(
                    detailUrl = details.film.detailUrl,
                    title = details.film.title,
                    coverUrl = details.film.coverUrl,
                    sizeBytes = dirSize(dir),
                    frameCount = details.frames.size,
                    hasAudio = details.film.hasAudio,
                    dir = dir
                )
            }
            ?.sortedBy { it.title.lowercase() }
            ?: emptyList()
    }

    fun totalSizeBytes(): Long = listCached().sumOf { it.sizeBytes }

    /** Deletes oldest cached films until total size is under [maxBytes]. */
    fun enforceLimit(maxBytes: Long) {
        if (maxBytes <= 0L) return
        val entries = listCached().sortedBy { it.dir.lastModified() }
        var total = entries.sumOf { it.sizeBytes }
        for (entry in entries) {
            if (total <= maxBytes) break
            val size = entry.sizeBytes
            deleteFilm(entry.detailUrl)
            total -= size
        }
    }

    fun deleteFilm(detailUrl: String) {
        memory.remove(detailUrl)
        (dirFor(detailUrl) ?: filmDir(detailUrl)).deleteRecursively()
    }

    fun clearAll() {
        memory.clear()
        root.deleteRecursively()
    }

    /** Writes a ZIP containing manifest.json, frames/, audio/. */
    suspend fun exportToZip(detailUrl: String, output: OutputStream): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = dirFor(detailUrl) ?: error("No cached film")
            val manifestFile = File(dir, MANIFEST)
            if (!manifestFile.isFile) error("No cached manifest")
            val manifest = JSONObject(manifestFile.readText())
            if (!manifest.optBoolean("complete", false)) error("Cache incomplete")
            ZipOutputStream(output.buffered()).use { zip ->
                fun putFile(name: String, file: File) {
                    if (!file.isFile) return
                    zip.putNextEntry(ZipEntry(name))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
                putFile("manifest.json", manifestFile)
                val frames = manifest.optJSONArray("frames") ?: JSONArray()
                for (i in 0 until frames.length()) {
                    val frame = frames.optJSONObject(i) ?: continue
                    val image = frame.optString("imageFile").takeIf { it.isNotBlank() }?.let { File(dir, it) }
                    val audio = frame.optString("audioFile").takeIf { it.isNotBlank() }?.let { File(dir, it) }
                    if (image != null) putFile("frames/${image.name}", image)
                    if (audio != null) putFile("audio/${audio.name}", audio)
                }
            }
        }
    }

    /** Directory for a film, found by manifest so legacy hash dirs still work. */
    private fun dirFor(detailUrl: String): File? {
        val direct = filmDir(detailUrl)
        if (File(direct, MANIFEST).isFile) return direct
        if (!root.isDirectory) return null
        return root.listFiles()?.firstOrNull { dir ->
            dir.isDirectory && runCatching {
                JSONObject(File(dir, MANIFEST).readText()).optString("detailUrl")
            }.getOrNull() == detailUrl
        }
    }

    private fun filmDir(detailUrl: String): File =
        File(root, sha256(detailUrl).take(32))

    private suspend fun downloadAsset(dir: File, asset: Asset?): String? {
        if (asset == null) return null
        if (!dir.isDirectory) {
            dir.mkdirs()
            // Another parallel download may have created it a moment ago.
            if (!dir.isDirectory) return null
        }
        val file = File(dir, "${asset.name}-${asset.url.hashCode().toString(16)}.${asset.extension}")
        if (file.isFile && file.length() > 0L) return file.toURI().toString()

        repeat(2) { attempt ->
            val temp = try {
                File.createTempFile("${file.name}-", ".tmp", file.parentFile)
            } catch (_: Exception) {
                return null
            }
            val downloaded = try {
                fetchToFile(asset.url, temp)
            } catch (e: CancellationException) {
                temp.delete()
                throw e
            }
            if (downloaded && temp.renameTo(file)) {
                return file.toURI().toString()
            }
            temp.delete()
            if (attempt == 0) delay(250L)
        }
        return null
    }

    private suspend fun fetchToFile(url: String, target: File): Boolean = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        val call = client.newCall(request)
        try {
            val response = call.awaitResponse()
            response.use { result ->
                if (!result.isSuccessful) return@withContext false
                val body = result.body ?: return@withContext false
                FileOutputStream(target).use { out ->
                    body.byteStream().use { it.copyTo(out) }
                }
                true
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: java.io.IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }
        })
    }

    private fun writeManifest(dir: File, details: FilmDetails, complete: Boolean) {
        runCatching {
            if (!dir.isDirectory) dir.mkdirs()
            val json = JSONObject().apply {
                put("version", 2)
                put("id", details.film.id)
                put("detailUrl", details.film.detailUrl)
                put("title", details.film.title)
                putOpt("coverUrl", details.film.coverUrl)
                putOpt("studio", details.film.studio)
                putOpt("year", details.film.year)
                putOpt("color", details.film.color)
                putOpt("imageType", details.film.imageType)
                putOpt("frameCount", details.film.frameCount)
                putOpt("author", details.film.author)
                putOpt("artist", details.film.artist)
                put("hasAudio", details.film.hasAudio || details.frames.any { it.audioUrl != null })
                put("categoryTags", JSONArray().apply {
                    details.film.categoryTags.forEach { put(it) }
                })
                putOpt("description", details.description)
                put("complete", complete)
                put("cachedAt", System.currentTimeMillis())
                put("frames", JSONArray().apply {
                    details.frames.forEach { frame ->
                        put(JSONObject().apply {
                            put("index", frame.index)
                            put("imageUrl", frame.imageUrl)
                            putOpt("audioUrl", frame.audioUrl)
                            putOpt("imageFile", frame.imageUrl.toLocalFileName())
                            putOpt("audioFile", frame.audioUrl?.toLocalFileName())
                            putOpt("durationMs", frame.durationMs)
                        })
                    }
                })
            }
            val target = File(dir, MANIFEST)
            val temp = File(dir, "$MANIFEST.tmp")
            temp.writeText(json.toString())
            if (!temp.renameTo(target)) {
                target.writeText(json.toString())
                temp.delete()
            }
        }
    }

    private fun readManifestJson(dir: File): JSONObject? =
        runCatching { JSONObject(File(dir, MANIFEST).readText()) }.getOrNull()

    private fun readCachedDetails(dir: File, json: JSONObject): FilmDetails? {
        if (!json.optBoolean("complete", false)) return null
        val framesJson = json.optJSONArray("frames") ?: return null
        val frames = ArrayList<FilmFrame>(framesJson.length())
        for (i in 0 until framesJson.length()) {
            val item = framesJson.optJSONObject(i) ?: continue
            val imageFile = item.optString("imageFile").takeIf { it.isNotBlank() } ?: return null
            val image = File(dir, imageFile).takeIf { it.isFile } ?: return null
            val audioFile = item.optString("audioFile").takeIf { it.isNotBlank() }
            val audio = audioFile?.let { name -> File(dir, name).takeIf { it.isFile } }
            val audioUrl = audio?.toURI()?.toString()
                ?: item.optString("audioUrl").takeIf { it.isNotBlank() }
            frames.add(
                FilmFrame(
                    index = item.optInt("index", i + 1),
                    imageUrl = image.toURI().toString(),
                    audioUrl = audioUrl,
                    durationMs = item.optLong("durationMs", -1L).takeIf { it >= 0L }
                )
            )
        }
        if (frames.isEmpty()) return null

        val tagsJson = json.optJSONArray("categoryTags")
        val tags = buildSet {
            if (tagsJson != null) {
                for (i in 0 until tagsJson.length()) {
                    tagsJson.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }
        val film = Film(
            id = json.optString("id").ifBlank { json.optString("detailUrl") },
            title = json.optString("title"),
            detailUrl = json.optString("detailUrl"),
            coverUrl = json.optString("coverUrl").takeIf { it.isNotBlank() },
            studio = json.optString("studio").takeIf { it.isNotBlank() },
            year = json.optInt("year", -1).takeIf { it > 0 },
            color = json.optString("color").takeIf { it.isNotBlank() },
            imageType = json.optString("imageType").takeIf { it.isNotBlank() },
            frameCount = json.optInt("frameCount", frames.size).takeIf { it > 0 },
            author = json.optString("author").takeIf { it.isNotBlank() },
            artist = json.optString("artist").takeIf { it.isNotBlank() },
            categoryTags = tags,
            hasAudio = json.optBoolean("hasAudio", false) || frames.any { it.audioUrl != null }
        )
        if (film.title.isBlank() || film.detailUrl.isBlank()) return null
        return FilmDetails(
            film = film,
            frames = frames,
            description = json.optString("description").takeIf { it.isNotBlank() }
        )
    }

    private fun String.toLocalFileName(): String? =
        if (startsWith("file:")) runCatching { File(URI(this)).name }.getOrNull() else null

    private fun dirSize(dir: File): Long =
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun extension(url: String): String = when {
        url.contains(".mp3", ignoreCase = true) -> "mp3"
        url.contains(".m4a", ignoreCase = true) -> "m4a"
        url.contains(".png", ignoreCase = true) -> "png"
        url.contains(".webp", ignoreCase = true) -> "webp"
        url.contains(".gif", ignoreCase = true) -> "gif"
        else -> "jpg"
    }

    private fun imageAsset(frame: FilmFrame) = Asset(
        url = frame.imageUrl,
        name = "img-${frame.index}",
        extension = extension(frame.imageUrl)
    )

    private fun audioAsset(frame: FilmFrame): Asset? = frame.audioUrl?.let { url ->
        Asset(url = url, name = "audio-${frame.index}", extension = extension(url))
    }

    private fun coverAsset(url: String?): Asset? = url?.let {
        Asset(url = it, name = "cover", extension = extension(it))
    }

    private fun hasCompleteManifest(dir: File): Boolean =
        readManifestJson(dir)?.optBoolean("complete", false) == true

    private fun FilmDetails.withResolved(resolved: Map<String, String>, coverUri: String?): FilmDetails = copy(
        film = film.copy(coverUrl = coverUri ?: film.coverUrl),
        frames = frames.map { frame ->
            frame.copy(
                imageUrl = resolved[frame.imageUrl] ?: frame.imageUrl,
                audioUrl = frame.audioUrl?.let { resolved[it] ?: it }
            )
        }
    )

    private data class Asset(
        val url: String,
        val name: String,
        val extension: String
    )

    /**
     * One staged download. Owns its own scope so leaving the viewer cancels it
     * explicitly through [close] instead of relying on composition effects.
     */
    inner class Session internal constructor(
        private val details: FilmDetails,
        private val cacheAudio: Boolean,
        private val persistOnComplete: Boolean,
        private val onProgress: (FilmCacheState) -> Unit,
        private val onFirstFramesReady: (FilmDetails) -> Unit,
        private val onComplete: (FilmDetails) -> Unit
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val key = details.film.detailUrl
        private val dir = filmDir(key)
        private val totalFrames = details.frames.size
        private val firstFrames = details.frames.take(FIRST_FRAMES_READY)
        private val firstCount = firstFrames.size
        private val downloaded: MutableSet<Int> =
            Collections.newSetFromMap(ConcurrentHashMap<Int, Boolean>())
        private val resolved = ConcurrentHashMap<String, String>()
        private val finished = CompletableDeferred<FilmDetails?>()
        private val firstPhaseDone = CompletableDeferred<Unit>()
        private val lock = Any()

        @Volatile private var coverUri: String? = null
        @Volatile private var closed = false
        @Volatile private var complete = false
        @Volatile private var remainingRequested = false

        fun start() {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        if (!hasCompleteManifest(dir)) dir.deleteRecursively()
                    }
                    if (totalFrames == 0) {
                        publish()
                        deliverFirstFrames(details)
                        finished.complete(null)
                        return@launch
                    }

                    coroutineScope {
                        launch { coverUri = downloadAsset(dir, coverAsset(details.film.coverUrl)) }
                        downloadFirstImages()
                    }
                    publish()
                    deliverFirstFrames(details.withResolved(resolved.toMap(), coverUri))
                    downloadFirstAudio()
                    if (totalFrames <= firstCount) {
                        finishIfPossible()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    publish()
                    finished.complete(null)
                } finally {
                    if (!firstPhaseDone.isCompleted) firstPhaseDone.complete(Unit)
                }
            }
        }

        /**
         * Called by the viewer when the user moves from the second to the third
         * frame. All remaining frames are then downloaded sequentially.
         */
        fun requestRemaining() {
            val shouldStart = synchronized(lock) {
                if (closed || complete || remainingRequested || !persistOnComplete ||
                    totalFrames <= firstCount
                ) {
                    false
                } else {
                    remainingRequested = true
                    true
                }
            }
            if (!shouldStart) return
            scope.launch {
                try {
                    firstPhaseDone.await()
                    downloadRemainingSequentially()
                    finishIfPossible()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    publish()
                    finished.complete(null)
                }
            }
        }

        suspend fun awaitCompletion(): FilmDetails? = finished.await()

        /** Cancels the session. An incomplete film is removed from disk. */
        fun close() {
            val wasClosed: Boolean
            val keep: Boolean
            synchronized(lock) {
                wasClosed = closed
                closed = true
                keep = complete
            }
            if (wasClosed) return
            scope.cancel()
            if (!finished.isCompleted) finished.cancel()
            if (!keep) {
                cleanupScope.launch {
                    // Give an in-flight cancellable call a moment to release files.
                    delay(100L)
                    if (!hasCompleteManifest(dir)) dir.deleteRecursively()
                }
            }
        }

        private suspend fun downloadFirstImages() {
            if (firstFrames.isEmpty()) return
            val permits = Semaphore(3)
            coroutineScope {
                firstFrames.forEach { frame ->
                    launch {
                        permits.withPermit {
                            val local = downloadAsset(dir, imageAsset(frame))
                            if (local != null) {
                                resolved[frame.imageUrl] = local
                                downloaded.add(frame.index)
                                publish()
                            }
                        }
                    }
                }
            }
        }

        private suspend fun downloadFirstAudio() {
            if (!cacheAudio) return
            firstFrames.forEach { frame ->
                val url = frame.audioUrl ?: return@forEach
                if (!resolved.containsKey(url)) {
                    downloadAsset(dir, audioAsset(frame))?.let { resolved[url] = it }
                }
            }
        }

        private suspend fun downloadRemainingSequentially() {
            for (frame in details.frames) {
                if (closed) return
                if (frame.index !in downloaded) {
                    val local = downloadAsset(dir, imageAsset(frame))
                    if (local != null) {
                        resolved[frame.imageUrl] = local
                        downloaded.add(frame.index)
                    }
                }
                if (cacheAudio) {
                    val url = frame.audioUrl
                    if (url != null && !resolved.containsKey(url)) {
                        downloadAsset(dir, audioAsset(frame))?.let { resolved[url] = it }
                    }
                }
                publish()
            }
        }

        private suspend fun finishIfPossible() {
            if (closed || complete) return
            if (!persistOnComplete) {
                finished.complete(null)
                return
            }
            val allImages = details.frames.all { resolved.containsKey(it.imageUrl) }
            val allAudio = !cacheAudio || details.frames.all { frame ->
                frame.audioUrl == null || resolved.containsKey(frame.audioUrl)
            }
            if (!allImages || !allAudio) {
                publish()
                finished.complete(null)
                return
            }

            val cached = details.withResolved(resolved.toMap(), coverUri)
            withContext(Dispatchers.IO) { writeManifest(dir, cached, complete = true) }
            memory[key] = cached
            complete = true
            val state = FilmCacheState(
                downloadedFrames = details.frames.map { it.index }.toSet(),
                totalFrames = totalFrames,
                complete = true
            )
            if (!closed) {
                withContext(callbackDispatcher) {
                    if (!closed) {
                        onProgress(state)
                        onComplete(cached)
                    }
                }
            }
            finished.complete(cached)
        }

        private suspend fun publish() {
            val state = FilmCacheState(
                downloadedFrames = downloaded.toSet(),
                totalFrames = totalFrames,
                complete = complete
            )
            if (closed) return
            withContext(callbackDispatcher) {
                if (!closed) onProgress(state)
            }
        }

        private suspend fun deliverFirstFrames(details: FilmDetails) {
            if (closed) return
            withContext(callbackDispatcher) {
                if (!closed) onFirstFramesReady(details)
            }
        }
    }

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"
        const val MANIFEST = "manifest.json"
        const val FIRST_FRAMES_READY = 5
    }
}
