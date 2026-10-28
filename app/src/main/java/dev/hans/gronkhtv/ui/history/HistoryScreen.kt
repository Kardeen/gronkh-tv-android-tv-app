package dev.hans.gronkhtv.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.WatchedEntry
import dev.hans.gronkhtv.ui.components.ErrorBox
import dev.hans.gronkhtv.ui.components.WatchedVideoCard
import dev.hans.gronkhtv.ui.components.categoryTitles
import dev.hans.gronkhtv.ui.theme.GronkhGreen
import dev.hans.gronkhtv.util.bigThumbnailUrl
import dev.hans.gronkhtv.util.formatDate
import dev.hans.gronkhtv.util.formatDuration
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

/**
 * Verlauf-Screen (GET /watched/history, nur angemeldet): Kachel im Stil der
 * Fortsetzen-Zeile der Startseite; CENTER startet den Player direkt am
 * zuletzt erreichten Punkt (offset_end, Sekunden) statt erst ins Detail zu
 * gehen.
 */
@Composable
fun HistoryScreen(
    loggedIn: Boolean,
    onOpenLogin: () -> Unit,
    onPlay: (uuid: String, episode: Int, startMs: Long) -> Unit,
    returnFocusVideoUuid: String? = null,
) {
    if (!loggedIn) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Verlauf",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Der Verlauf zeigt, was zuletzt geschaut wurde, " +
                    "und springt an die passende Stelle zurueck. " +
                    "Er ist nur mit Anmeldung bei gronkh.tv verfuegbar.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onOpenLogin) { Text("Anmelden") }
        }
        return
    }

    var entries by remember { mutableStateOf<List<WatchedEntry>>(emptyList()) }
    var page by remember { mutableStateOf(0) }
    var lastPage by remember { mutableStateOf(1) }
    var total by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val returnFocus = remember(returnFocusVideoUuid) { FocusRequester() }
    var focusRestored by remember(returnFocusVideoUuid) { mutableStateOf(false) }

    LaunchedEffect(entries, returnFocusVideoUuid) {
        if (!focusRestored && returnFocusVideoUuid != null && entries.any { it.video.id == returnFocusVideoUuid }) {
            delay(100)
            returnFocus.requestFocus()
            focusRestored = true
        }
    }

    suspend fun loadNext() {
        if (loading || page >= lastPage) return
        loading = true
        error = null
        try {
            val next = page + 1
            val chunk = GronkhApi.watchedHistory(next)
            // Ein Video kann mehrere geschaute Sessions im Verlauf haben -
            // die Aeltere haette den Fortschritt rueckwaerts gedreht. Server
            // liefert newest-first; nach der ISO-Spalte lexikografisch
            // sortiert gewinnt zusaetzlich auch dann der juengste Eintrag,
            // wenn der Server einmal die Reihenfolge kippen sollte (Sortier-
            // anfall ueber mehrere Seiten: jede Seite dedupliziert fuer sich,
            // aeltere Doppel gaengigkomen erst auf Schaden-verschobenen Seiten).
            val known = entries.map { it.video.id }.toMutableSet()
            val fresh = mutableListOf<WatchedEntry>()
            for (entry in chunk.data.sortedByDescending { it.createdAt }) {
                if (entry.video.id.isNotEmpty() && known.add(entry.video.id)) fresh += entry
            }
            entries = entries + fresh
            page = next
            lastPage = chunk.meta.lastPage
            total = chunk.meta.total
        } catch (e: Exception) {
            error = "Fehler beim Laden: ${e.message}"
        } finally {
            loading = false
        }
    }

    fun retry() {
        scope.launch { loadNext() }
    }

    LaunchedEffect(Unit) { loadNext() }

    val gridState = rememberLazyGridState()
    val shouldLoadMore by derivedStateOf {
        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        lastVisible >= entries.size - 4
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && !loading && error == null) loadNext()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Verlauf",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (total > 0) {
                Text(
                    text = "$total Videos im Verlauf",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        when {
            entries.isEmpty() && loading ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Lade Verlauf …",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            entries.isEmpty() && error != null ->
                ErrorBox(message = error ?: "Unbekannter Fehler", onRetry = ::retry)
            entries.isEmpty() ->
                Text(
                    text = "Noch nichts geschaut.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(
                    count = entries.size,
                    // Danach im Raster neu sortierbar: UUID als Key reicht -
                    // Kachel hoert zu genau EINEM Video.
                    key = { index -> entries[index].video.id.ifEmpty { "idx-$index" } },
                ) { index ->
                    val entry = entries[index]
                    WatchedVideoCard(
                        title = entry.video.title,
                        thumbnail = entry.video.urls.thumbnail,
                        positionSec = entry.offsetEnd,
                        durationSec = entry.video.meta.duration,
                        lastWatched = entry.createdAt,
                        categoryTitles = entry.video.categoryTitles(),
                        focusRequester = if (entry.video.id == returnFocusVideoUuid) returnFocus else null,
                        onClick = {
                            onPlay(entry.video.id, entry.video.episode, entry.offsetEnd * 1000)
                        },
                    )
                }
                item(span = { GridItemSpan(2) }) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            loading -> Text(
                                text = "Lade weitere …",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            error != null -> Button(onClick = ::retry) {
                                Text("Erneut versuchen")
                            }
                            page >= lastPage -> Text(
                                text = "Ende der Liste",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Verlauf-Kachel wie die Fortsetzen-Karte der Startseite: Thumbnail,
 * Fortschrittsbalken (offset_end / Dauer), "Weiter bei ...", Zuletzt-Datum.
 */
@Composable
private fun WatchedCard(
    entry: WatchedEntry,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier,
        scale = CardDefaults.scale(focusedScale = 1.06f),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                // _720-Variante ist nicht fuer jedes Video garantiert; image
                // Fehler -> Fallback auf das Original-Thumbnail (wie VideoCard).
                var thumbUrl by remember(entry.video.id) {
                    mutableStateOf(bigThumbnailUrl(entry.video.urls.thumbnail))
                }
                AsyncImage(
                    model = thumbUrl,
                    contentDescription = entry.video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                    onState = { state ->
                        if (state is AsyncImagePainter.State.Error &&
                            thumbUrl != entry.video.urls.thumbnail
                        ) {
                            thumbUrl = entry.video.urls.thumbnail
                        }
                    },
                )
                // Kategorie-Pill oben links, gleicher Stil wie in VideoCard.
                val categoryTitle = entry.video.chapters.firstOrNull()?.category?.title
                if (categoryTitle != null) {
                    Text(
                        text = categoryTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                val duration = entry.video.meta.duration
                val fraction = if (duration > 0)
                    (entry.offsetEnd.toFloat() / duration).coerceIn(0f, 1f)
                else 0f
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .background(Color.Black.copy(alpha = 0.6f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(4.dp)
                            .background(GronkhGreen),
                    )
                }
            }
            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                Text(
                    text = entry.video.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Weiter bei ${formatDuration(entry.offsetEnd)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = "Zuletzt am ${formatDate(entry.createdAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
