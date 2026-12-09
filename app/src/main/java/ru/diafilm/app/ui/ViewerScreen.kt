package ru.diafilm.app.ui

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.diafilm.app.R
import ru.diafilm.app.catalog.FilmDetails
import ru.diafilm.app.settings.AppSettings
import ru.diafilm.app.source.DiafilmySource
import ru.diafilm.app.source.FilmCache
import ru.diafilm.app.viewer.DisplayMode
import ru.diafilm.app.viewer.FrameAudioPlayer
import ru.diafilm.app.viewer.ViewerFrame
import ru.diafilm.app.viewer.ViewerProgressStore

@Composable
fun ViewerScreen(
    source: DiafilmySource,
    filmCache: FilmCache,
    detailUrl: String,
    title: String,
    settings: AppSettings,
    onToggleProgressBar: () -> Unit,
    onToggleAutoAdvance: () -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var details by remember(detailUrl) { mutableStateOf<FilmDetails?>(null) }
    var loading by remember(detailUrl) { mutableStateOf(true) }
    var error by remember(detailUrl) { mutableStateOf<String?>(null) }
    var downloadedFrames by remember(detailUrl) { mutableStateOf<Set<Int>>(emptySet()) }
    var reloadKey by remember { mutableIntStateOf(0) }
    val sessionState = remember(detailUrl) { mutableStateOf<FilmCache.Session?>(null) }
    val strings = LocalStrings.current

    LaunchedEffect(detailUrl, reloadKey) {
        loading = true
        error = null
        downloadedFrames = emptySet()
        sessionState.value?.close()
        sessionState.value = null

        // Offline-first: a complete cached copy needs no network at all.
        val cached = filmCache.cachedDetails(detailUrl)
        if (cached != null) {
            details = cached
            downloadedFrames = cached.frames.map { it.index }.toSet()
            loading = false
            return@LaunchedEffect
        }

        val raw = try {
            source.loadFilm(detailUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val fallback = filmCache.cachedDetails(detailUrl)
            if (fallback != null) {
                details = fallback
                downloadedFrames = fallback.frames.map { it.index }.toSet()
            } else {
                error = e.message ?: strings.viewerLoadFailed
            }
            loading = false
            return@LaunchedEffect
        }

        val session = filmCache.startSession(
            details = raw,
            cacheAudio = settings.cacheAudio,
            persistOnComplete = settings.cacheOnOpen,
            onProgress = { state -> downloadedFrames = state.downloadedFrames },
            onFirstFramesReady = { ready ->
                details = ready
                loading = false
            },
            onComplete = { complete ->
                details = complete
                downloadedFrames = complete.frames.map { it.index }.toSet()
            }
        )
        sessionState.value = session
    }

    DisposableEffect(detailUrl) {
        onDispose {
            sessionState.value?.close()
            sessionState.value = null
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val current = details
        when {
            current != null -> ViewerContent(
                details = current,
                settings = settings,
                showProgress = settings.showProgressBar,
                downloadedFrames = downloadedFrames,
                onRequestRemaining = { sessionState.value?.requestRemaining() },
                onToggleProgressBar = onToggleProgressBar,
                onToggleAutoAdvance = onToggleAutoAdvance,
                onBack = onBack,
                onOpenSettings = onOpenSettings
            )

            error != null -> ViewerError(
                title = title,
                message = error!!,
                onRetry = { reloadKey++ },
                onBack = onBack
            )

            loading -> ViewerStatus(
                title = title,
                message = LocalStrings.current.viewerLoading,
                showProgress = true
            )

            else -> ViewerStatus(
                title = title,
                message = LocalStrings.current.noFrames,
                showProgress = false
            )
        }
    }
}

@Composable
private fun ViewerContent(
    details: FilmDetails,
    settings: AppSettings,
    showProgress: Boolean,
    downloadedFrames: Set<Int>,
    onRequestRemaining: () -> Unit,
    onToggleProgressBar: () -> Unit,
    onToggleAutoAdvance: () -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val frames = details.frames
    if (frames.isEmpty()) {
        ViewerStatus(
            title = details.film.title,
            message = LocalStrings.current.noFrames,
            showProgress = false
        )
        return
    }

    val context = LocalContext.current
    val detailUrl = details.film.detailUrl
    val progressStore = remember { ViewerProgressStore(context) }
    val favorites = remember { AppServices.favorites(context) }

    var index by remember(detailUrl) {
        mutableIntStateOf(progressStore.lastFrame(detailUrl).coerceIn(0, frames.lastIndex))
    }
    var controlsVisible by remember { mutableStateOf(true) }
    var displayMode by remember(detailUrl) {
        mutableStateOf(progressStore.displayMode(detailUrl, settings.defaultDisplayMode))
    }
    var soundEnabled by remember { mutableStateOf(details.film.hasAudio) }
    var isFavorite by remember(detailUrl) { mutableStateOf(favorites.contains(detailUrl)) }

    LaunchedEffect(index) { progressStore.saveLastFrame(detailUrl, index) }
    LaunchedEffect(displayMode) { progressStore.saveDisplayMode(detailUrl, displayMode) }

    // The rest of the film starts downloading only when the user moves from
    // the second frame to the third (or any later frame).
    LaunchedEffect(index) {
        if (index >= 2) onRequestRemaining()
    }

    val goPrevious: () -> Unit = { if (index > 0) index-- }
    val goNext: () -> Unit = { if (index < frames.lastIndex) index++ }

    val player = remember { FrameAudioPlayer(context) }
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentIndexState = remember { mutableIntStateOf(index) }
    val autoAdvanceState = remember { mutableStateOf(settings.autoAdvance) }
    val soundEnabledState = remember { mutableStateOf(soundEnabled) }
    val framesState = remember { mutableStateOf(frames) }
    currentIndexState.intValue = index
    autoAdvanceState.value = settings.autoAdvance
    soundEnabledState.value = soundEnabled
    framesState.value = frames

    DisposableEffect(player) {
        player.onFragmentEnded = {
            val i = currentIndexState.intValue
            val fs = framesState.value
            val frame = fs.getOrNull(i)
            val hasAudio = soundEnabledState.value && !frame?.audioUrl.isNullOrBlank()
            if (autoAdvanceState.value && hasAudio && i < fs.lastIndex) {
                goNext()
            }
        }
        onDispose {
            player.stop()
            player.close()
        }
    }

    DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> player.pause()
                Lifecycle.Event.ON_START -> player.resume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Immersive viewer: system bars stay hidden. (MainActivity also hides them.)
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { /* keep hidden; MainActivity handles global policy */ }
    }

    LaunchedEffect(index, soundEnabled, frames) {
        val audioUrl = frames.getOrNull(index)?.audioUrl
        if (soundEnabled) player.play(audioUrl) else player.stop()
    }

    // Auto-advance for frames without playable audio. Audio frames advance in
    // the player's onFragmentEnded callback above.
    LaunchedEffect(index, settings.autoAdvance, soundEnabled, settings.frameDurationSec, frames) {
        if (!settings.autoAdvance) return@LaunchedEffect
        if (index >= frames.lastIndex) return@LaunchedEffect
        val audioUrl = frames.getOrNull(index)?.audioUrl
        val hasPlayableAudio = soundEnabled && !audioUrl.isNullOrBlank()
        if (hasPlayableAudio) return@LaunchedEffect
        delay(settings.frameDurationSec.coerceIn(3, 60) * 1000L)
        if (index < frames.lastIndex) goNext()
    }
    val downloadedPositions = remember(frames, downloadedFrames) {
        frames.withIndex()
            .filter { downloadedFrames.contains(it.value.index) }
            .map { it.index }
            .toSet()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Long press anywhere (2 s) toggles the UI. A dedicated timer runs
            // alongside pointer handling, so a motionless finger is detected
            // without waiting for another pointer event.
            .pointerInput(Unit) {
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial
                        )
                        val slop = viewConfiguration.touchSlop
                        var moved = false
                        var longPressed = false
                        val holdJob = launch {
                            delay(LONG_PRESS_MS)
                            if (!moved) {
                                longPressed = true
                                controlsVisible = !controlsVisible
                            }
                        }
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val dx = change.position.x - down.position.x
                                val dy = change.position.y - down.position.y
                                if (dx * dx + dy * dy > slop * slop) moved = true
                                // After a long press, eat the release so overlay
                                // buttons don't also fire their click action.
                                if (longPressed) change.consume()
                                if (!change.pressed || moved) break
                            }
                        } finally {
                            holdJob.cancel()
                        }
                    }
                }
            }
    ) {
        AnimatedContent(
            targetState = index,
            transitionSpec = {
                if (targetState > initialState) {
                    (slideInVertically(animationSpec = tween(220)) { it }) togetherWith
                        (slideOutVertically(animationSpec = tween(220)) { -it })
                } else {
                    (slideInVertically(animationSpec = tween(220)) { -it }) togetherWith
                        (slideOutVertically(animationSpec = tween(220)) { it })
                }
            },
            label = "frame-slide"
        ) { currentIndex ->
            ViewerFrame(
                frame = frames[currentIndex],
                displayMode = displayMode,
                controlsHidden = !controlsVisible,
                invertSwipe = settings.invertSwipe,
                onPrevious = goPrevious,
                onNext = goNext,
                onToggleControls = { controlsVisible = !controlsVisible },
                onShowControls = { controlsVisible = true }
            )
        }

        // Viewed frames are orange, downloaded frames light grey, the rest dark
        // grey. Independent from controls visibility.
        if (showProgress) {
            FrameProgressBar(
                total = frames.size,
                viewed = index + 1,
                downloadedPositions = downloadedPositions,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(4.dp)
            )
        }

        if (controlsVisible) {
            ViewerTopBar(
                title = details.film.title,
                index = index,
                total = frames.size,
                displayMode = displayMode,
                showProgress = showProgress,
                isFavorite = isFavorite,
                autoAdvance = settings.autoAdvance,
                onToggleFavorite = {
                    isFavorite = favorites.toggle(details.film)
                },
                onBack = onBack,
                onHide = { controlsVisible = false },
                onCycleDisplayMode = { displayMode = displayMode.next() },
                onToggleAutoAdvance = onToggleAutoAdvance,
                onToggleProgressBar = onToggleProgressBar,
                onOpenSettings = onOpenSettings
            )
            ViewerBottomControls(
                hasPrevious = index > 0,
                hasNext = index < frames.lastIndex,
                onPrevious = goPrevious,
                onNext = goNext
            )
        }
    }
}

private const val LONG_PRESS_MS = 2000L

private val ProgressViewed = Color(0xFFFF9F43)
private val ProgressDownloaded = Color(0xFFBDBDBD)
private val ProgressRemaining = Color(0xFF2C2C2C)

@Composable
private fun FrameProgressBar(
    total: Int,
    viewed: Int,
    downloadedPositions: Set<Int>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (total <= 0) return@Canvas
        val segment = size.width / total
        for (position in 0 until total) {
            val color = when {
                position < viewed -> ProgressViewed
                position in downloadedPositions -> ProgressDownloaded
                else -> ProgressRemaining
            }
            drawRect(
                color = color,
                topLeft = Offset(position * segment, 0f),
                size = Size(segment + 0.5f, size.height)
            )
        }
    }
}

@Composable
private fun ViewerTopBar(
    title: String,
    index: Int,
    total: Int,
    displayMode: DisplayMode,
    showProgress: Boolean,
    isFavorite: Boolean,
    autoAdvance: Boolean,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
    onHide: () -> Unit,
    onCycleDisplayMode: () -> Unit,
    onToggleAutoAdvance: () -> Unit,
    onToggleProgressBar: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val strings = LocalStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (showProgress) 5.dp else 0.dp)
            .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onBack) { Text("←", color = MaterialTheme.colorScheme.onSurface, fontSize = 20.sp) }
        IconButton(onClick = onOpenSettings) {
            Icon(
                painter = painterResource(R.drawable.ic_menu),
                contentDescription = strings.settings,
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        TextButton(onClick = onToggleFavorite) {
            Text(
                text = if (isFavorite) "★" else "☆",
                color = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontSize = 20.sp
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = strings.frameOf(index, total),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                style = MaterialTheme.typography.labelSmall
            )
        }
        TextButton(onClick = onToggleAutoAdvance) {
            Text(
                text = if (autoAdvance) "↓" else "↕",
                color = if (autoAdvance) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontSize = 18.sp
            )
        }
        TextButton(onClick = onCycleDisplayMode) {
            Text(
                text = displayMode.label(strings),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 12.sp
            )
        }
        TextButton(onClick = onToggleProgressBar) {
            Text(
                text = if (showProgress) "▓" else "░",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp
            )
        }
        IconButton(onClick = onHide) {
            Icon(
                painter = painterResource(R.drawable.ic_triangle_up),
                contentDescription = strings.hideControls,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ViewerBottomControls(
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onPrevious, enabled = hasPrevious) {
                Text("◀", color = MaterialTheme.colorScheme.onSurface, fontSize = 28.sp)
            }
            TextButton(onClick = onNext, enabled = hasNext) {
                Text("▶", color = MaterialTheme.colorScheme.onSurface, fontSize = 28.sp)
            }
        }
    }
}

@Composable
private fun ViewerStatus(
    title: String,
    message: String,
    showProgress: Boolean
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.size(12.dp))
        if (showProgress) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.size(12.dp))
        }
        Text(text = message, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f))
    }
}

@Composable
private fun ViewerError(
    title: String,
    message: String,
    onRetry: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.size(8.dp))
        Text(text = message, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f))
        Spacer(modifier = Modifier.size(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onRetry) { Text(LocalStrings.current.retry) }
            Button(onClick = onBack) { Text(LocalStrings.current.back) }
        }
    }
}

private fun DisplayMode.next(): DisplayMode = when (this) {
    DisplayMode.FIT_4_3 -> DisplayMode.FILL_HEIGHT
    DisplayMode.FILL_HEIGHT -> DisplayMode.STRETCH
    DisplayMode.STRETCH -> DisplayMode.FIT_4_3
}

private fun DisplayMode.label(strings: Strings): String = when (this) {
    DisplayMode.FIT_4_3 -> strings.modeFit
    DisplayMode.FILL_HEIGHT -> strings.modeFill
    DisplayMode.STRETCH -> strings.modeStretch
}
