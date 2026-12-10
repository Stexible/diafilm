package ru.diafilm.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import ru.diafilm.app.R
import ru.diafilm.app.catalog.CatalogSearch
import ru.diafilm.app.catalog.Category
import ru.diafilm.app.catalog.CategoryPage
import ru.diafilm.app.catalog.Film
import ru.diafilm.app.catalog.SiteCategories
import ru.diafilm.app.source.DiafilmySource

private const val MAX_DETAIL_CHECKS = 60
private const val DETAIL_CHECK_CONCURRENCY = 4
private const val VERIFY_DEBOUNCE_MS = 400L
private const val MIN_CATEGORY_QUERY_LENGTH = 2

/** Column count for the category grid: adaptive size, at most 10 columns. */
internal fun categoryGridColumns(width: Dp): Int =
    (width / 180.dp).toInt().coerceIn(2, 10)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryScreen(
    source: DiafilmySource,
    onOpenFilm: (Film) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val defaultCategory = SiteCategories.all.first()
    var categoryUrl by rememberSaveable { mutableStateOf(defaultCategory.url) }
    var categoryTitle by rememberSaveable { mutableStateOf(defaultCategory.title) }
    var categoryCount by rememberSaveable { mutableStateOf(defaultCategory.count) }
    var page by rememberSaveable { mutableIntStateOf(1) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<CategoryPage?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var grid by rememberSaveable { mutableStateOf(true) }
    var catalog by remember { mutableStateOf<List<Film>?>(null) }
    var catalogLoading by remember { mutableStateOf(false) }
    var catalogError by remember { mutableStateOf<String?>(null) }
    var catalogReloadKey by remember { mutableIntStateOf(0) }
    var voicedUrls by remember { mutableStateOf<Set<String>?>(null) }
    var voicedLoading by remember { mutableStateOf(false) }
    var voicedError by remember { mutableStateOf<String?>(null) }
    var voicedReloadKey by remember { mutableIntStateOf(0) }
    var verifiedResults by remember { mutableStateOf<List<Film>>(emptyList()) }
    var verifyRunning by remember { mutableStateOf(false) }
    var verifyDone by remember { mutableIntStateOf(0) }
    var verifyTotal by remember { mutableIntStateOf(0) }
    var verifyError by remember { mutableStateOf<String?>(null) }
    var verifyReloadKey by remember { mutableIntStateOf(0) }
    val detailsCache = remember { mutableMapOf<String, Film>() }
    val strings = LocalStrings.current
    val searching = query.isNotBlank()
    val resetVerificationState: () -> Unit = {
        verifiedResults = emptyList()
        verifyRunning = false
        verifyDone = 0
        verifyTotal = 0
        verifyError = null
    }

    LaunchedEffect(categoryUrl, page, reloadKey, searching) {
        if (searching) return@LaunchedEffect
        loading = true
        error = null
        try {
            result = source.filmsInCategory(categoryUrl, page)
        } catch (_: CancellationException) {
            throw CancellationException()
        } catch (e: Exception) {
            error = e.message ?: strings.catalogLoadFailed
        }
        loading = false
    }

    // Search always runs over the full catalogue loaded from base.php, never
    // only over the currently open category page.
    LaunchedEffect(searching, catalogReloadKey) {
        if (!searching || catalog != null) return@LaunchedEffect
        catalogLoading = true
        catalogError = null
        try {
            catalog = source.loadFullCatalog()
        } catch (_: CancellationException) {
            throw CancellationException()
        } catch (e: Exception) {
            catalogError = e.message ?: strings.catalogLoadFailed
        }
        catalogLoading = false
    }

    val selectedCategory = SiteCategories.all.firstOrNull { it.url == categoryUrl }
    val activeTag = selectedCategory?.tag
    val voicedTag = SiteCategories.voiced.tag
    val categoryIsVoiced = activeTag != null && activeTag.equals(voicedTag, ignoreCase = true)
    val needsVoicedSet = searching && categoryIsVoiced
    val categoryFilteredSearch = searching && activeTag != null && !categoryIsVoiced
    val queryTooShort = categoryFilteredSearch &&
        query.trim().length < MIN_CATEGORY_QUERY_LENGTH
    val needsDetailCheck = categoryFilteredSearch && !queryTooShort

    // base.php has no category/audio flags. The "Озвученные диафильмы" category
    // is a single page, so its film list is used as the voiced set.
    LaunchedEffect(needsVoicedSet, voicedReloadKey) {
        if (!needsVoicedSet || voicedUrls != null) return@LaunchedEffect
        voicedLoading = true
        voicedError = null
        try {
            val voicedPage = source.filmsInCategory(SiteCategories.voiced.url, 1)
            voicedUrls = voicedPage.films.map { it.detailUrl }.toSet()
        } catch (_: CancellationException) {
            throw CancellationException()
        } catch (e: Exception) {
            voicedError = e.message ?: strings.catalogLoadFailed
        }
        voicedLoading = false
    }

    val films = result?.films.orEmpty()

    val instantMatches = remember(catalog, query, voicedUrls, categoryUrl) {
        val matches = CatalogSearch.searchAll(catalog.orEmpty(), query)
        if (needsVoicedSet) {
            val voiced = voicedUrls
            if (voiced == null) emptyList() else matches.filter { it.detailUrl in voiced }
        } else {
            matches
        }
    }

    // For a concrete category the catalogue row has no category field, so the
    // membership of the already-narrowed search matches is verified from their
    // film pages. This avoids downloading whole category listings.
    LaunchedEffect(needsDetailCheck, instantMatches, activeTag, verifyReloadKey) {
        if (!needsDetailCheck) {
            verifiedResults = emptyList()
            verifyRunning = false
            verifyDone = 0
            verifyTotal = 0
            verifyError = null
            return@LaunchedEffect
        }
        val tag = activeTag ?: return@LaunchedEffect
        // Wait a little so typing another letter cancels this round before it
        // starts fetching film pages.
        delay(VERIFY_DEBOUNCE_MS)
        verifyRunning = true
        verifyError = null
        verifyTotal = instantMatches.size
        verifyDone = 0
        verifiedResults = emptyList()
        val candidates = instantMatches.take(MAX_DETAIL_CHECKS)
        val collected = mutableListOf<Film>()
        var checked = 0
        try {
            candidates.chunked(DETAIL_CHECK_CONCURRENCY).forEach { chunk ->
                val loaded = coroutineScope {
                    chunk.map { film ->
                        async {
                            val details = detailsCache[film.detailUrl] ?: try {
                                source.loadFilm(film.detailUrl).film.also {
                                    detailsCache[film.detailUrl] = it
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                            film to details
                        }
                    }.awaitAll()
                }
                loaded.forEach { (film, details) ->
                    val inCategory = details?.categoryTags
                        ?.any { it.equals(tag, ignoreCase = true) } ?: true
                    if (inCategory) collected += details ?: film
                }
                checked += chunk.size
                verifyDone = checked
                verifiedResults = collected.toList()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            verifyError = e.message ?: strings.catalogLoadFailed
        }
        verifyRunning = false
    }

    val displayedFilms = if (needsDetailCheck) verifiedResults else instantMatches
    val verifyPending = needsDetailCheck && instantMatches.isNotEmpty() && verifyTotal == 0
    val showCappedNote = needsDetailCheck && !verifyRunning &&
        verifyDone > 0 && verifyTotal > verifyDone

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    Row {
                        IconButton(onClick = onBack) { Text("←", color = MaterialTheme.colorScheme.onBackground) }
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                painter = painterResource(R.drawable.ic_menu),
                                contentDescription = strings.settings,
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                },
                title = { Text(strings.categoryTitle) },
                actions = {
                    TextButton(onClick = { grid = !grid }) {
                        Text(if (grid) strings.listView else strings.gridView)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(SiteCategories.all, key = { it.url }) { item ->
                    FilterChip(
                        selected = item.url == categoryUrl,
                        onClick = {
                            if (item.url != categoryUrl) {
                                categoryUrl = item.url
                                categoryTitle = item.title
                                categoryCount = item.count
                                page = 1
                                query = ""
                                resetVerificationState()
                            }
                        },
                        label = { Text(item.title) }
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    resetVerificationState()
                },
                label = {
                    Text(
                        if (activeTag != null) strings.searchInCategoryLabel
                        else strings.filterOnPage
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            )

            Text(
                text = when {
                    !searching -> strings.categoryHeader(categoryTitle, categoryCount, page)
                    activeTag != null ->
                        strings.searchCategoryResults(categoryTitle, displayedFilms.size)
                    else -> strings.searchAcrossCatalog(displayedFilms.size)
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            if (searching && verifyRunning) {
                Text(
                    text = strings.searchProgress(verifyDone, verifyTotal),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            } else if (showCappedNote) {
                Text(
                    text = strings.searchCapped(verifyDone, verifyTotal),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            when {
                searching -> when {
                    queryTooShort -> Box(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            strings.minQueryHint,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    catalogLoading -> Box(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }

                    catalogError != null -> RetryColumn(
                        message = catalogError!!,
                        retry = strings.retry,
                        onRetry = {
                            catalog = null
                            catalogReloadKey++
                        },
                        modifier = Modifier.weight(1f)
                    )

                    needsVoicedSet && voicedLoading -> Box(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }

                    needsVoicedSet && voicedError != null -> RetryColumn(
                        message = voicedError!!,
                        retry = strings.retry,
                        onRetry = {
                            voicedUrls = null
                            voicedReloadKey++
                        },
                        modifier = Modifier.weight(1f)
                    )

                    verifyError != null -> RetryColumn(
                        message = verifyError!!,
                        retry = strings.retry,
                        onRetry = {
                            resetVerificationState()
                            verifyReloadKey++
                        },
                        modifier = Modifier.weight(1f)
                    )

                    (verifyRunning || verifyPending) && displayedFilms.isEmpty() -> Box(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }

                    displayedFilms.isEmpty() -> Box(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(strings.nothingFound, color = MaterialTheme.colorScheme.onBackground)
                    }

                    else -> FilmCollection(
                        films = displayedFilms,
                        grid = grid,
                        onOpenFilm = onOpenFilm,
                        modifier = Modifier.weight(1f)
                    )
                }

                loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }

                error != null -> RetryColumn(
                    message = error!!,
                    retry = strings.retry,
                    onRetry = { reloadKey++ },
                    modifier = Modifier.weight(1f)
                )

                else -> {
                    if (films.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(strings.nothingFound, color = MaterialTheme.colorScheme.onBackground)
                        }
                    } else {
                        FilmCollection(
                            films = films,
                            grid = grid,
                            onOpenFilm = onOpenFilm,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    val total = maxOf(result?.totalPages ?: 1, page)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(onClick = { page = (page - 1).coerceAtLeast(1) }, enabled = page > 1) {
                            Text(strings.previousPage)
                        }
                        Text(
                            strings.pageOf(page, total),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        TextButton(
                            onClick = { page = (page + 1).coerceAtMost(total) },
                            enabled = page < total
                        ) { Text(strings.nextPage) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilmCollection(
    films: List<Film>,
    grid: Boolean,
    onOpenFilm: (Film) -> Unit,
    modifier: Modifier
) {
    if (grid) {
        BoxWithConstraints(modifier = modifier) {
            // Up to 10 columns on very wide screens; fewer columns mean larger
            // cards on phones and tablets.
            val columns = categoryGridColumns(maxWidth)
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(films, key = { it.detailUrl }) { film ->
                    CategoryFilmCard(film, onOpenFilm, large = false)
                }
            }
        }
    } else {
        LazyColumnOfFilms(films, onOpenFilm, modifier)
    }
}

@Composable
private fun RetryColumn(
    message: String,
    retry: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(message, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(8.dp))
        Button(onClick = onRetry) { Text(retry) }
    }
}

@Composable
private fun LazyColumnOfFilms(
    films: List<Film>,
    onOpenFilm: (Film) -> Unit,
    modifier: Modifier
) {
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(films, key = { it.detailUrl }) { film ->
            CategoryFilmCard(film, onOpenFilm, large = true)
        }
    }
}

@Composable
private fun CategoryFilmCard(
    film: Film,
    onOpenFilm: (Film) -> Unit,
    large: Boolean
) {
    Card(
        onClick = { onOpenFilm(film) },
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        if (large) {
            Row(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                Cover(film, Modifier.size(72.dp))
                Spacer(Modifier.size(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        film.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        buildList {
                            film.year?.let { add(it.toString()) }
                            film.frameCount?.let { add("$it ${LocalStrings.current.framesSuffix}") }
                            if (film.hasAudio) add(LocalStrings.current.withSound)
                        }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
                FavoriteButton(film)
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth().padding(6.dp)) {
                Cover(film, Modifier.fillMaxWidth().aspectRatio(4f / 3f))
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        film.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    FavoriteButton(film)
                }
            }
        }
    }
}

@Composable
private fun Cover(film: Film, modifier: Modifier) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (film.coverUrl != null) {
            AsyncImage(
                model = film.coverUrl,
                contentDescription = film.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                film.title.take(1),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
