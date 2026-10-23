package dev.hans.gronkhtv.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.Video
import dev.hans.gronkhtv.ui.categories.AggCategory
import dev.hans.gronkhtv.ui.categories.CategoryAggregator
import dev.hans.gronkhtv.ui.categories.CategoryCache
import dev.hans.gronkhtv.ui.components.PaginatedVideoGrid
import dev.hans.gronkhtv.ui.components.SystemField
import dev.hans.gronkhtv.ui.components.hideIme

private const val MAX_SEARCH_LEN = 100

/**
 * Suche mit System-Tastatur - wie bei den Anmelde-Feldern tippt man auf dem
 * TV-IME (Gboard TV bzw. Fire TV-Keyboard), das sich bei Fokus auf dem Feld
 * oeffnet; das fruehere eigene On-Screen-Keyboard an dieser Stelle ist
 * entfallen. Ergebnisse und Kategorie-Treffer laden live pro Zeichen
 * (der Debounce dafuer sitzt im PaginatedVideoGrid; leere Begriffe laesst
 * die API-Seite komplett weg, siehe GronkhApi.search).
 */
@Composable
fun SearchScreen(
    onOpenVideo: (Video) -> Unit,
    onOpenCategory: (slug: String, title: String) -> Unit = { _, _ -> },
) {
    var query by rememberSaveable { mutableStateOf("") }
    var categories by remember { mutableStateOf(CategoryCache.entries) }
    var videoCount by remember(query) { mutableStateOf(0) }
    var videoLoaded by remember(query) { mutableStateOf(false) }
    var videoFocusPending by remember(query) { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    // Fokus-Anker fuer DOWN aus dem Suchfeld: erste Kategorie-Kachel wenn
    // Treffer vorhanden, sonst erste sichtbare Karte im Ergebnis-Raster
    // (PaginatedVideoGrid haengt den Requester an die oberste Karte).
    val categoryFocus = remember { FocusRequester() }
    val resultsFocus = remember { FocusRequester() }
    val view = LocalView.current
    val keyboardManager = LocalSoftwareKeyboardController.current

    // Teilt sich mit dem Kategorien-Screen dieselbe Auslesung (Mutex + Cache)
    LaunchedEffect(Unit) {
        CategoryAggregator.collect { entries, _ -> categories = entries }
    }

    LaunchedEffect(Unit) { runCatching { fieldFocus.requestFocus() } }

    val matches = remember(query, categories) {
        val q = query.trim()
        if (q.isEmpty()) emptyList()
        else categories
            .orEmpty()
            .filter { it.title.contains(q, ignoreCase = true) }
    }

    LaunchedEffect(videoFocusPending, videoCount, videoLoaded, matches) {
        if (videoFocusPending) {
            when {
                videoCount > 0 -> {
                    withFrameNanos { }
                    if (runCatching { resultsFocus.requestFocus() }.isSuccess) {
                        videoFocusPending = false
                    }
                }
                videoLoaded -> {
                    if (matches.isNotEmpty()) runCatching { categoryFocus.requestFocus() }
                    videoFocusPending = false
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Das Feld bleibt oben; darunter teilen sich Kategorien und Videos
        // den Platz, sobald beide Ergebnisarten vorhanden sind.
        Column(modifier = Modifier.fillMaxSize().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Suche",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Box(modifier = Modifier.padding(horizontal = 24.dp)) {
                SystemField(
                    label = "Suchbegriff",
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "per D-Pad tippen",
                    maxLen = MAX_SEARCH_LEN,
                    passwordType = false,
                    showPlain = false,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
                    isActive = false,
                    focusRequester = fieldFocus,
                    onActivate = {},
                    onImeAction = {
                        hideIme(view, keyboardManager)
                        videoFocusPending = true
                    },
                    // DOWN: das BasicTextField wuerde UP/DOWN fuer den Cursor
                    // schlucken, daher gezielt in die Ergebnisse anziehen
                    // (runCatching, falls noch keine Karte komponiert ist -
                    // dann bleibt der Fokus im Feld). UP zurueck ins Feld
                    // schafft der Fokus-Suchlauf allein (Karten liegen
                    // jetzt komplett unterhalb des Feldes).
                    onNavNext = {
                        // Erst das IME schlieﻑen: bleibt es beim RUNTER aus dem
                        // Feld offen, ueberdeckt/schraenkt es die Ergebnis-Flaeche
                        // ein (Fire TV: Titel der unteren Karten nicht lesbar).
                        // UP zurueck ins Feld oeffnet die Tast sofort wieder
                        // (showIme bei Fokus-Gewinn siehe SystemField).
                        hideIme(view, keyboardManager)
                        val aimed = if (matches.isNotEmpty()) categoryFocus else resultsFocus
                        runCatching { aimed.requestFocus() }
                    },
                )
            }
            val hasCategories = matches.isNotEmpty()
            val hasVideos = videoCount > 0
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (hasCategories) {
                    CategoryList(
                        matches = matches,
                        onOpenCategory = onOpenCategory,
                        loading = query.trim().isNotEmpty() && CategoryCache.entries == null,
                        columns = if (hasVideos) 2 else 6,
                        firstCardFocus = categoryFocus,
                        modifier = Modifier.weight(if (hasVideos) 0.38f else 1f),
                    )
                }
                if (hasVideos || !hasCategories || !videoLoaded) {
                    PaginatedVideoGrid(
                        loaderKey = query.trim(),
                        loader = { page -> GronkhApi.search(query = query.trim(), page = page) },
                        onVideoClick = onOpenVideo,
                        columns = if (hasCategories) 3 else 2,
                        focusFirstItemRequester = resultsFocus,
                        onResultsCount = { videoCount = it },
                        onInitialLoadComplete = { videoLoaded = true },
                        modifier = Modifier.weight(if (hasCategories && hasVideos) 0.62f else 1f),
                    )
                }
            }
        }
    }
}

/**
 * Passende Kategorien zur aktuellen Suche als Raster, wie auf der Kategorien-Seite:
 * Auswahl fuehrt auf die Kategorie-Seite mit allen VODs dieser Kategorie.
 */
@Composable
private fun CategoryList(
    matches: List<AggCategory>,
    onOpenCategory: (slug: String, title: String) -> Unit,
    loading: Boolean,
    columns: Int,
    firstCardFocus: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    if (matches.isEmpty() && !loading) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = if (loading) "Sammle Kategorien …" else "Passende Kategorien",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp),
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(matches, key = { index, category ->
                "${category.slug}-$index"
            }) { index, category ->
                Card(
                    onClick = { onOpenCategory(category.slug, category.title) },
                    scale = CardDefaults.scale(focusedScale = 1.06f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (index == 0 && firstCardFocus != null) {
                                Modifier.focusRequester(firstCardFocus)
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(3f / 4f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            category.boxart?.let { url ->
                                AsyncImage(
                                    model = url,
                                    contentDescription = category.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Text(
                            text = category.title,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                        )
                        Text(
                            text = "${category.videoCount} Videos",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
