package ru.diafilm.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.diafilm.app.settings.SettingsStore
import ru.diafilm.app.source.CachedFilmInfo
import ru.diafilm.app.source.FilmCache

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CacheScreen(
    filmCache: FilmCache,
    onOpenFilm: (String, String) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsStore = remember { SettingsStore(context) }

    var cached by remember { mutableStateOf<List<CachedFilmInfo>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingExportUrl by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var showClearDialog by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }

    fun refresh() {
        val limitMb = settingsStore.read().cacheLimitMb
        filmCache.enforceLimit(limitMb.toLong() * 1024L * 1024L)
        cached = filmCache.listCached()
        selected = selected.intersect(cached.map { it.detailUrl }.toSet())
    }

    LaunchedEffect(filmCache) { refresh() }
    // The screen may be restored from a saved state after watching a film;
    // refresh whenever the app comes back to the foreground as well.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        val detailUrl = pendingExportUrl
        pendingExportUrl = null
        if (uri == null || detailUrl == null) return@rememberLauncherForActivityResult
        scope.launch {
            exporting = true
            val result = withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    filmCache.exportToZip(detailUrl, out)
                } ?: Result.failure(IllegalStateException("No output stream"))
            }
            status = if (result.isSuccess) s.exportDone else s.exportFailed
            exporting = false
        }
    }

    fun startExport(item: CachedFilmInfo) {
        pendingExportUrl = item.detailUrl
        exportLauncher.launch(safeZipName(item.title))
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = { TextButton(onClick = onBack) { Text(s.back) } },
                title = { Text(s.cacheTitle) },
                actions = { TextButton(onClick = onOpenSettings) { Text(s.settings) } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.primary,
                    actionIconContentColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val totalBytes = cached.sumOf { it.sizeBytes }
            Text(
                text = s.usedSpace(totalBytes.toDouble() / (1024.0 * 1024.0), cached.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(
                    onClick = { selected = cached.map { it.detailUrl }.toSet() },
                    enabled = cached.isNotEmpty()
                ) { Text(s.selectAll) }
                TextButton(
                    onClick = { selected = emptySet() },
                    enabled = selected.isNotEmpty()
                ) { Text(s.clearSelection) }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { showClearDialog = true },
                    enabled = cached.isNotEmpty()
                ) { Text(s.clearAll) }
            }

            if (selected.isNotEmpty()) {
                TextButton(
                    onClick = {
                        selected.forEach { filmCache.deleteFilm(it) }
                        selected = emptySet()
                        status = null
                        refresh()
                    },
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) { Text("${s.deleteSelected} (${selected.size})") }
            }

            status?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            if (cached.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = s.cacheEmpty,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(cached, key = { it.detailUrl }) { item ->
                        val isSelected = item.detailUrl in selected
                        CachedFilmCard(
                            item = item,
                            selected = isSelected,
                            onToggleSelected = {
                                selected = if (isSelected) selected - item.detailUrl else selected + item.detailUrl
                            },
                            onPlay = { onOpenFilm(item.detailUrl, item.title) },
                            onSave = { if (!exporting) startExport(item) },
                            onDelete = {
                                filmCache.deleteFilm(item.detailUrl)
                                status = null
                                refresh()
                            },
                            playLabel = s.play,
                            saveLabel = s.saveToDevice,
                            deleteLabel = s.confirm,
                            framesSuffix = s.framesSuffix,
                            withSoundLabel = s.withSound
                        )
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(s.clearCacheTitle) },
            text = { Text(s.clearCacheMessage) },
            confirmButton = {
                TextButton(onClick = {
                    filmCache.clearAll()
                    selected = emptySet()
                    status = null
                    showClearDialog = false
                    refresh()
                }) { Text(s.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text(s.cancel) }
            }
        )
    }
}

@Composable
private fun CachedFilmCard(
    item: CachedFilmInfo,
    selected: Boolean,
    onToggleSelected: () -> Unit,
    onPlay: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    playLabel: String,
    saveLabel: String,
    deleteLabel: String,
    framesSuffix: String,
    withSoundLabel: String
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Checkbox(checked = selected, onCheckedChange = { onToggleSelected() })
            AsyncImage(
                model = item.coverUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 64.dp, height = 88.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                val meta = buildList {
                    add(formatBytes(item.sizeBytes))
                    if (item.frameCount > 0) add("${item.frameCount} $framesSuffix")
                    if (item.hasAudio) add(withSoundLabel)
                }.joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onPlay,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text(playLabel)
                    }
                    TextButton(
                        onClick = onSave,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text(saveLabel)
                    }
                    TextButton(onClick = onDelete, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                        Text(deleteLabel)
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 1.0) "%.1f MB".format(mb) else "%.0f KB".format(bytes.toDouble() / 1024.0)
}

private fun safeZipName(title: String): String {
    val base = title
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .replace(Regex("\\s+"), " ")
        .trim()
        .trim('.')
        .take(80)
        .ifBlank { "diafilm" }
    return "$base.zip"
}
