package ru.diafilm.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.diafilm.app.settings.AppSettings
import ru.diafilm.app.settings.AppTheme
import ru.diafilm.app.settings.SettingsStore
import ru.diafilm.app.settings.colorScheme
import ru.diafilm.app.settings.glassBackgroundBrush

@Composable
fun DiafilmApp() {
    val context = LocalContext.current
    val settingsStore = remember { SettingsStore(context) }
    var settings by remember { mutableStateOf(settingsStore.read()) }
    fun updateSettings(change: (AppSettings) -> AppSettings) {
        val next = change(settings)
        settings = next
        settingsStore.save(next)
    }

    val source = remember { AppServices.source(context) }
    val filmCache = remember { AppServices.filmCache(context) }

    var screen by rememberSaveable { mutableStateOf("catalog") }
    var filmUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var filmTitle by rememberSaveable { mutableStateOf("") }
    var filmOrigin by rememberSaveable { mutableStateOf("catalog") }
    var sectionOrigin by rememberSaveable { mutableStateOf("catalog") }
    var catalogRefreshRequest by rememberSaveable { mutableIntStateOf(0) }
    var pendingCatalogRefresh by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val stateHolder = rememberSaveableStateHolder()
    val drawerFocusRequester = remember { FocusRequester() }
    val openSettings: () -> Unit = {
        scope.launch {
            drawerState.open()
            // Move the remote-control/keyboard focus into the menu instead of
            // leaving it on the burger button that opened it.
            delay(350)
            if (drawerState.isOpen) runCatching { drawerFocusRequester.requestFocus() }
        }
    }

    fun openSection(target: String) {
        if (screen != target) sectionOrigin = screen
        screen = target
        scope.launch { drawerState.close() }
    }

    val drawerOpen = drawerState.isOpen
    BackHandler(enabled = drawerOpen) { scope.launch { drawerState.close() } }
    BackHandler(enabled = !drawerOpen && screen == "viewer") { screen = filmOrigin }
    BackHandler(enabled = !drawerOpen && screen == "categories") { screen = "catalog" }
    BackHandler(enabled = !drawerOpen && screen in setOf("favorites", "cache", "about")) {
        screen = sectionOrigin
    }

    val localized = strings(settings.language)
    val glassBrush = settings.theme.glassBackgroundBrush()
    val blurContent = settings.theme == AppTheme.VIBE && drawerOpen
    MaterialTheme(colorScheme = settings.theme.colorScheme()) {
        CompositionLocalProvider(LocalStrings provides localized) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    SettingsDrawerContent(
                        settings = settings,
                        onChange = { next -> updateSettings { next } },
                        onRefreshCatalog = {
                            pendingCatalogRefresh = true
                            catalogRefreshRequest++
                            openSection("catalog")
                        },
                        onOpenCategories = { openSection("categories") },
                        onOpenFavorites = { openSection("favorites") },
                        onOpenCache = { openSection("cache") },
                        onOpenAbout = { openSection("about") },
                        firstItemFocusRequester = drawerFocusRequester
                    )
                }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (glassBrush != null) Modifier.background(glassBrush) else Modifier)
                        .then(if (blurContent) Modifier.blur(18.dp) else Modifier)
                ) {
                    when (screen) {
                        "categories" -> stateHolder.SaveableStateProvider("categories") {
                            CategoryScreen(
                                source = source,
                                onOpenFilm = { film ->
                                    filmUrl = film.detailUrl
                                    filmTitle = film.title
                                    filmOrigin = "categories"
                                    screen = "viewer"
                                },
                                onBack = { screen = "catalog" },
                                onOpenSettings = openSettings
                            )
                        }

                        "favorites" -> stateHolder.SaveableStateProvider("favorites") {
                            FavoritesScreen(
                                onOpenFilm = { film ->
                                    filmUrl = film.detailUrl
                                    filmTitle = film.title
                                    filmOrigin = "favorites"
                                    screen = "viewer"
                                },
                                onBack = { screen = sectionOrigin },
                                onOpenSettings = openSettings
                            )
                        }

                        "cache" -> stateHolder.SaveableStateProvider("cache") {
                            CacheScreen(
                                filmCache = filmCache,
                                onOpenFilm = { url, cacheTitle ->
                                    filmUrl = url
                                    filmTitle = cacheTitle
                                    filmOrigin = "cache"
                                    screen = "viewer"
                                },
                                onBack = { screen = sectionOrigin },
                                onOpenSettings = openSettings
                            )
                        }

                        "about" -> stateHolder.SaveableStateProvider("about") {
                            AboutScreen(
                                onBack = { screen = sectionOrigin },
                                onOpenSettings = openSettings
                            )
                        }

                        "viewer" -> if (filmUrl != null) {
                            stateHolder.SaveableStateProvider("film:${filmUrl}") {
                                ViewerScreen(
                                    source = source,
                                    filmCache = filmCache,
                                    detailUrl = filmUrl!!,
                                    title = filmTitle,
                                    settings = settings,
                                    drawerOpen = drawerOpen,
                                    onToggleProgressBar = {
                                        updateSettings { it.copy(showProgressBar = !it.showProgressBar) }
                                    },
                                    onToggleAutoAdvance = {
                                        updateSettings { it.copy(autoAdvance = !it.autoAdvance) }
                                    },
                                    onBack = { screen = filmOrigin },
                                    onOpenSettings = openSettings
                                )
                            }
                        }

                        else -> stateHolder.SaveableStateProvider("catalog") {
                            CatalogScreen(
                                source = source,
                                onOpenFilm = { film ->
                                    filmUrl = film.detailUrl
                                    filmTitle = film.title
                                    filmOrigin = "catalog"
                                    screen = "viewer"
                                },
                                onOpenCategories = { openSection("categories") },
                                onOpenSettings = openSettings,
                                refreshRequest = catalogRefreshRequest,
                                forceRefresh = pendingCatalogRefresh,
                                onRefreshApplied = { pendingCatalogRefresh = false }
                            )
                        }
                    }
                }
            }
        }
    }
}
