package ru.diafilm.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import ru.diafilm.app.catalog.Film

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
    onOpenFilm: (Film) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val store = remember { AppServices.favorites(context) }
    var favorites by remember { mutableStateOf(store.all()) }
    var selectionMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingRemove by remember { mutableStateOf<Film?>(null) }
    var showBulkRemoveDialog by remember { mutableStateOf(false) }

    fun refresh() {
        favorites = store.all()
        selected = selected.intersect(favorites.map { it.detailUrl }.toSet())
    }

    fun exitSelection() {
        selectionMode = false
        selected = emptySet()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (selectionMode) {
                        TextButton(onClick = { exitSelection() }) { Text(s.cancel) }
                    } else {
                        TextButton(onClick = onBack) { Text(s.back) }
                    }
                },
                title = {
                    Text(
                        if (selectionMode) s.selectedCount(selected.size)
                        else s.favoritesTitle
                    )
                },
                actions = {
                    if (selectionMode) {
                        TextButton(
                            onClick = { selected = favorites.map { it.detailUrl }.toSet() },
                            enabled = favorites.isNotEmpty()
                        ) { Text(s.selectAll) }
                    } else {
                        TextButton(onClick = onOpenSettings) { Text(s.settings) }
                    }
                },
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
            if (selectionMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(
                        onClick = { selected = emptySet() },
                        enabled = selected.isNotEmpty()
                    ) { Text(s.clearSelection) }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = { showBulkRemoveDialog = true },
                        enabled = selected.isNotEmpty()
                    ) { Text("${s.deleteSelected} (${selected.size})") }
                }
            }

            if (favorites.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = s.favoritesEmpty,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(favorites, key = { it.detailUrl }) { film ->
                        val isSelected = film.detailUrl in selected
                        FavoriteFilmCard(
                            film = film,
                            selectionMode = selectionMode,
                            selected = isSelected,
                            onOpen = { onOpenFilm(film) },
                            onToggleSelected = {
                                selected = if (isSelected) {
                                    selected - film.detailUrl
                                } else {
                                    selected + film.detailUrl
                                }
                            },
                            onLongPress = {
                                selectionMode = true
                                selected = selected + film.detailUrl
                            },
                            onRemove = { pendingRemove = film },
                            framesSuffix = s.framesSuffix,
                            withSoundLabel = s.withSound
                        )
                    }
                }
            }
        }
    }

    pendingRemove?.let { film ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text(s.removeFavoriteQuestion) },
            text = { Text(film.title) },
            confirmButton = {
                TextButton(onClick = {
                    store.remove(film.detailUrl)
                    pendingRemove = null
                    refresh()
                }) { Text(s.yes) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) { Text(s.no) }
            }
        )
    }

    if (showBulkRemoveDialog) {
        AlertDialog(
            onDismissRequest = { showBulkRemoveDialog = false },
            title = { Text(s.deleteSelectedQuestion(selected.size)) },
            confirmButton = {
                TextButton(onClick = {
                    store.removeAll(selected)
                    showBulkRemoveDialog = false
                    exitSelection()
                    refresh()
                }) { Text(s.yes) }
            },
            dismissButton = {
                TextButton(onClick = { showBulkRemoveDialog = false }) { Text(s.no) }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteFilmCard(
    film: Film,
    selectionMode: Boolean,
    selected: Boolean,
    onOpen: () -> Unit,
    onToggleSelected: () -> Unit,
    onLongPress: () -> Unit,
    onRemove: () -> Unit,
    framesSuffix: String,
    withSoundLabel: String
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelected() else onOpen() },
                onLongClick = { if (selectionMode) onToggleSelected() else onLongPress() }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Checkbox(checked = selected, onCheckedChange = { onToggleSelected() })
                Spacer(Modifier.width(4.dp))
            }
            AsyncImage(
                model = film.coverUrl,
                contentDescription = film.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 72.dp, height = 96.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = film.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                val meta = buildList {
                    film.year?.let { add(it.toString()) }
                    film.frameCount?.let { add("$it $framesSuffix") }
                    if (film.hasAudio) add(withSoundLabel)
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                    )
                }
            }
            if (!selectionMode) {
                TextButton(onClick = onRemove) {
                    Text(
                        text = "★",
                        fontSize = 30.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
