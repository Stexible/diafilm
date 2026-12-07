package ru.diafilm.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import ru.diafilm.app.catalog.Film

@Composable
fun FavoriteButton(
    film: Film,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val store = remember { AppServices.favorites(context) }
    var isFavorite by remember(film.detailUrl) { mutableStateOf(store.contains(film.detailUrl)) }
    TextButton(
        onClick = { isFavorite = store.toggle(film) },
        modifier = modifier
    ) {
        Text(
            text = if (isFavorite) "★" else "☆",
            color = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
            fontSize = 20.sp
        )
    }
}
