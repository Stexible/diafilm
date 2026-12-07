package ru.diafilm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.diafilm.app.R
import ru.diafilm.app.catalog.CatalogSearch
import ru.diafilm.app.catalog.Film
import ru.diafilm.app.source.DiafilmySource

private const val CATALOG_PAGE_SIZE = 200

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogScreen(
    source: DiafilmySource,
    onOpenFilm: (Film) -> Unit,
    onOpenCategories: () -> Unit,
    onOpenSettings: () -> Unit,
    refreshRequest: Int = 0,
    forceRefresh: Boolean = false,
    onRefreshApplied: () -> Unit = {}
) {
    val s = LocalStrings.current
    var catalog by remember { mutableStateOf<List<Film>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var visibleCount by rememberSaveable { mutableIntStateOf(CATALOG_PAGE_SIZE) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadKey, refreshRequest) {
        // The catalogue is fetched on first launch and then only when the user
        // presses "Refresh"; the flag is cleared so later visits reuse the cache.
        val force = forceRefresh
        if (force) onRefreshApplied()
        loading = true
        error = null
        try {
            catalog = source.loadFullCatalog(force)
        } catch (_: kotlinx.coroutines.CancellationException) {
            throw kotlinx.coroutines.CancellationException()
        } catch (e: Exception) {
            error = e.message ?: s.catalogLoadFailed
        }
        loading = false
    }

    val allFilms = catalog.orEmpty()
    val films = remember(allFilms, query, visibleCount) {
        if (query.isBlank()) allFilms.take(visibleCount) else CatalogSearch.searchAll(allFilms, query)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            painter = painterResource(R.drawable.ic_menu),
                            contentDescription = s.settings,
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                title = { Text(s.appTitle) },
                actions = {
                    TextButton(onClick = onOpenCategories) { Text(s.categories) }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                label = { Text(s.catalogSearch) },
                singleLine = true,
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        TextButton(onClick = { query = "" }) { Text(s.catalogReset) }
                    }
                }
            )

            when {
                loading -> LoadingCatalog(s.catalogLoading, s.catalogFirstLaunch)
                error != null -> CatalogError(s.catalogLoadFailed, error!!, s.retry) { reloadKey++ }
                else -> {
                    val countText = when {
                        query.isBlank() -> s.catalogCount(allFilms.size, films.size)
                        films.isEmpty() -> s.nothingFound
                        else -> s.catalogFound(films.size, false)
                    }
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(films, key = { it.detailUrl }) { film ->
                            FilmRow(film = film, onClick = { onOpenFilm(film) })
                        }
                        if (query.isBlank() && films.size < allFilms.size) {
                            item(key = "load-more") {
                                // Compose only reaches this item when the user
                                // scrolls near the end of the visible slice.
                                LaunchedEffect(Unit) {
                                    visibleCount = (visibleCount + CATALOG_PAGE_SIZE)
                                        .coerceAtMost(allFilms.size)
                                }
                                Spacer(Modifier.height(1.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingCatalog(loading: String, firstLaunch: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(12.dp))
        Text(loading, color = MaterialTheme.colorScheme.onBackground)
        Text(
            firstLaunch,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun CatalogError(title: String, message: String, retry: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
        Spacer(modifier = Modifier.height(8.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f))
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onRetry) { Text(retry) }
    }
}

@Composable
private fun FilmRow(film: Film, onClick: () -> Unit) {
    val s = LocalStrings.current
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = film.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    film.year?.let { add(it.toString()) }
                    film.studio?.let { add(it) }
                    film.author?.let { add(it) }
                    film.frameCount?.let { add("$it ${s.framesSuffix}") }
                }.joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            FavoriteButton(film)
        }
    }
}
