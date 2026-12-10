package ru.diafilm.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ru.diafilm.app.settings.AppLanguage
import ru.diafilm.app.settings.AppSettings
import ru.diafilm.app.settings.AppTheme
import ru.diafilm.app.viewer.DisplayMode

@Composable
fun SettingsDrawerContent(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onRefreshCatalog: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenCache: () -> Unit,
    onOpenAbout: () -> Unit,
    firstItemFocusRequester: FocusRequester? = null
) {
    val s = LocalStrings.current
    // The drawer is deliberately more opaque than normal glass surfaces so
    // menu text stays readable; the content behind it is blurred by the host.
    val drawerColor = if (settings.theme == AppTheme.VIBE) {
        Color(0xFA14141A)
    } else {
        MaterialTheme.colorScheme.surface
    }
    ModalDrawerSheet(
        drawerContainerColor = drawerColor,
        drawerContentColor = MaterialTheme.colorScheme.onSurface,
        drawerTonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text(
                text = s.settings,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(12.dp))

            Section(s.navigationSection) {
                NavRow(s.refreshCatalog, onRefreshCatalog, firstItemFocusRequester)
                NavRow(s.categories, onOpenCategories)
                NavRow(s.favorites, onOpenFavorites)
                NavRow(s.cache, onOpenCache)
                NavRow(s.about, onOpenAbout)
            }

            Section(s.themeSection) {
                RadioRow(s.themeDiafilm, settings.theme == AppTheme.DIAFILM) {
                    onChange(settings.copy(theme = AppTheme.DIAFILM))
                }
                RadioRow(s.themeLight, settings.theme == AppTheme.LIGHT) {
                    onChange(settings.copy(theme = AppTheme.LIGHT))
                }
                RadioRow(s.themeDark, settings.theme == AppTheme.DARK) {
                    onChange(settings.copy(theme = AppTheme.DARK))
                }
                RadioRow(s.themeVibe, settings.theme == AppTheme.VIBE) {
                    onChange(settings.copy(theme = AppTheme.VIBE))
                }
            }

            Section(s.defaultModeSection) {
                RadioRow(s.modeFit, settings.defaultDisplayMode == DisplayMode.FIT_4_3) {
                    onChange(settings.copy(defaultDisplayMode = DisplayMode.FIT_4_3))
                }
                RadioRow(s.modeFill, settings.defaultDisplayMode == DisplayMode.FILL_HEIGHT) {
                    onChange(settings.copy(defaultDisplayMode = DisplayMode.FILL_HEIGHT))
                }
                RadioRow(s.modeStretch, settings.defaultDisplayMode == DisplayMode.STRETCH) {
                    onChange(settings.copy(defaultDisplayMode = DisplayMode.STRETCH))
                }
            }

            Section(s.languageSection) {
                RadioRow(s.languageRussian, settings.language == AppLanguage.RU) {
                    onChange(settings.copy(language = AppLanguage.RU))
                }
                RadioRow(s.languageEnglish, settings.language == AppLanguage.EN) {
                    onChange(settings.copy(language = AppLanguage.EN))
                }
            }

            Section(s.displaySection) {
                SwitchRow(
                    label = s.progressBar,
                    checked = settings.showProgressBar,
                    onCheckedChange = { onChange(settings.copy(showProgressBar = it)) }
                )
                SwitchRow(
                    label = s.hideUiByDefault,
                    checked = settings.hideUiByDefault,
                    onCheckedChange = { onChange(settings.copy(hideUiByDefault = it)) }
                )
                SwitchRow(
                    label = s.autoAdvance,
                    checked = settings.autoAdvance,
                    onCheckedChange = { onChange(settings.copy(autoAdvance = it)) }
                )
                Text(
                    text = s.frameDuration,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = 8.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(3, 5, 8, 12).forEach { sec ->
                        RadioRow(
                            label = s.frameDurationSeconds(sec),
                            selected = settings.frameDurationSec == sec,
                            modifier = Modifier.weight(1f)
                        ) { onChange(settings.copy(frameDurationSec = sec)) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(20, 30, 60).forEach { sec ->
                        RadioRow(
                            label = s.frameDurationSeconds(sec),
                            selected = settings.frameDurationSec == sec,
                            modifier = Modifier.weight(1f)
                        ) { onChange(settings.copy(frameDurationSec = sec)) }
                    }
                    Spacer(Modifier.weight(1f))
                }
                Text(
                    text = s.longPressHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                    modifier = Modifier.padding(top = 10.dp)
                )
            }

            Section(s.cachingSection) {
                SwitchRow(
                    label = s.cacheOnOpen,
                    checked = settings.cacheOnOpen,
                    onCheckedChange = { onChange(settings.copy(cacheOnOpen = it)) }
                )
                SwitchRow(
                    label = s.cacheAudio,
                    checked = settings.cacheAudio,
                    onCheckedChange = { onChange(settings.copy(cacheAudio = it)) }
                )
                Text(
                    text = s.cacheLimit,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = 8.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(250, 500, 1000).forEach { mb ->
                        RadioRow(
                            label = s.cacheLimitValue(mb),
                            selected = settings.cacheLimitMb == mb,
                            modifier = Modifier.weight(1f)
                        ) { onChange(settings.copy(cacheLimitMb = mb)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary
    )
    Spacer(Modifier.height(4.dp))
    content()
    HorizontalDivider(
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
        modifier = Modifier.padding(vertical = 12.dp)
    )
}

@Composable
private fun RadioRow(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun NavRow(
    label: String,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    val targetModifier = Modifier
        .fillMaxWidth()
        .then(if (focusRequester == null) Modifier else Modifier.focusRequester(focusRequester))
        .then(if (focusRequester == null) Modifier else Modifier.focusProperties { canFocus = true })
        .clickable(onClick = onClick)
        .padding(vertical = 8.dp)
    Row(
        modifier = targetModifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "›  $label",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
