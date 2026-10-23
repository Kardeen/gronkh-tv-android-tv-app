package dev.hans.gronkhtv.ui.categories

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class AggCategory(
    val slug: String,
    val title: String,
    val boxart: String?,
    val videoCount: Int,
)

/**
 * In-Memory-Cache, damit Kategorien nicht bei jedem Besuch neu
 * geladen werden muessen (die Gesamtliste kommt seitenweise aus
 * der Kategorien-Suche der API).
 */
object CategoryCache {
    var entries: List<AggCategory>? = null
    var complete: Boolean = false
}

/**
 * Laedt alle Kategorien ueber die Kategorien-Suche (ohne query -> Gesamtliste,
 * 20 pro Seite) und berichtet nach jedem Chunk den aktuellen Stand. Weitere
 * Aufrufer (z. B. die Suche) landen ueber den Mutex in derselben Auslesung
 * statt doppelt zu laden.
 */
object CategoryAggregator {
    private val mutex = Mutex()

    suspend fun collect(onProgress: (entries: List<AggCategory>, percent: Int) -> Unit) {
        mutex.withLock {
            // Bereits vorhandene Auslesung nicht fortsetzen, sonst wuerden die
            // Videokennungen durch erneutes Durchsuchen doppelt zaehlen.
            // Prozent 100 auch fuer einen unvollstaendigen Cache (nach einem
            // Fehler): er wird nicht weiter gesammelt, fuer den Screen ist
            // die Liste damit final.
            CategoryCache.entries?.let { existing ->
                onProgress(existing, 100)
                return
            }
            val collected = LinkedHashMap<String, AggCategory>()
            try {
                supervisorScope {
                    // Erst die Gesamtseitenzahl ermitteln, dann in Chunk parallel laden
                    val first = GronkhApi.categorySearch(query = null, page = 1)
                    mergePage(first, collected)
                    val lastPage = first.meta.lastPage
                    CategoryCache.entries = collected.values.sortedByDescending { it.videoCount }
                    onProgress(CategoryCache.entries ?: collected.values.toList(), if (lastPage > 1) 0 else 100)
                    chunkedPages(2..lastPage, chunkSize = 8).forEach { chunk ->
                        chunk.map { page ->
                            async {
                                runCatching { GronkhApi.categorySearch(query = null, page = page) }
                                    .onSuccess { mergePage(it, collected) }
                            }
                        }.awaitAll()
                        val merged = collected.values.sortedByDescending { it.videoCount }
                        CategoryCache.entries = merged
                        onProgress(merged, ((chunk.max() + 1) * 100 / lastPage).coerceAtMost(100))
                    }
                    CategoryCache.complete = true
                }
            } catch (e: Exception) {
                // Bei Fehlern zeigen wir, was bisher gesammelt wurde; als
                // Prozent 100 gemeldet, damit das Raster samt Fokus erscheint,
                // statt ewig den Ladehinweis zu zeigen (ein unvollstaendiger
                // Cache wird anschliessend nicht weiter gesammelt).
                if (collected.isNotEmpty()) {
                    val partial = collected.values.sortedByDescending { it.videoCount }
                    CategoryCache.entries = partial
                    onProgress(partial, 100)
                }
            }
        }
    }

    private fun mergePage(paged: dev.hans.gronkhtv.data.model.PagedCategories, into: LinkedHashMap<String, AggCategory>) {
        paged.data.forEach { category ->
            if (category.videosCount == 0 && category.chaptersCount == 0) {
                // Nie benutzte Kategorien (weder VODs noch Kapitel) ausblenden
                return@forEach
            }
            into[category.slug] = AggCategory(
                slug = category.slug,
                title = category.title,
                boxart = category.urls.boxarts?.lg ?: category.urls.boxarts?.md,
                videoCount = category.videosCount,
            )
        }
    }

    private fun chunkedPages(range: IntRange, chunkSize: Int): List<List<Int>> =
        range.chunked(chunkSize)
}

@Composable
fun CategoriesScreen(
    onOpenCategory: (slug: String, title: String) -> Unit,
    onOpenVideo: (Video) -> Unit,
) {
    var categories by remember { mutableStateOf(CategoryCache.entries) }
    var progress by remember { mutableStateOf(if (CategoryCache.complete) 100 else 0) }
    // Fokus-Ziel fuer die oberste Karte: erst anzapfen, wenn die Sammlung
    // fertig ist (siehe LaunchedEffect unten).
    val firstCardFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        CategoryAggregator.collect { entries, percent ->
            progress = percent
            // Das Raster erst mit der FERTIGEN Liste komponieren: waehrend
            // des Sammelns wird stueckweise re-sortiert, ein frueher Fokus
            // auf der Teilliste wuerde mit seiner Karte nach unten wandern
            // und das Raster dabei mitten in die Liste scrollen. Mit der
            // fertigen Liste landet der Fokus verlaesslich oben.
            if (percent >= 100) categories = entries
        }
        // Das spaetere Aufbauen des Rasters triggert den Auto-Fokus nicht
        // mehr, daher gezielt auf die oberste Karte legen; das kurze delay
        // gibt der Komposition der fertigen Liste Zeit. Ohne Karten (leere
        // Liste) gibt es nichts anzuzapfen.
        delay(100)
        if (categories?.isNotEmpty() == true) firstCardFocus.requestFocus()
    }

    Column(modifier = Modifier.fillMaxSize().padding(top = 24.dp)) {
        Text(
            text = "Kategorien",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Text(
            text = if (progress in 1..99) "Sammle Kategorien … $progress%" else "aus der Kategorien-Suche",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        val list = categories
        if (list == null) {
            LoadingPlaceholder()
        } else if (list.isEmpty()) {
            Text("Keine Kategorien gefunden.", modifier = Modifier.padding(24.dp))
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 132.dp),
                contentPadding = PaddingValues(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(list, key = { _, category -> category.slug }) { index, category ->
                    Card(
                        onClick = { onOpenCategory(category.slug, category.title) },
                        scale = CardDefaults.scale(focusedScale = 1.06f),
                        // Oberste Karte als Fokus-Anker: das Raster erscheint erst
                        // mit der fertigen Liste (siehe LaunchedEffect), daher
                        // gezielt anzapfen statt auf Auto-Fokus zu hoffen.
                        modifier = if (index == 0) Modifier.focusRequester(firstCardFocus) else Modifier,
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(3f / 4f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                category.boxart?.let { url ->
                                    AsyncImage(
                                        model = url,
                                        contentDescription = category.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f),
                                    )
                                }
                            }
                            Text(
                                text = category.title,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                            )
                            Text(
                                text = "${category.videoCount} Videos",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingPlaceholder() {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Text(
            text = "Sammle Kategorien aus allen Videos …",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(24.dp).fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
    }
}
