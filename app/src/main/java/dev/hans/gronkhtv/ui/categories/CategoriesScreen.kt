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
import androidx.compose.foundation.lazy.grid.items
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
import kotlinx.coroutines.supervisorScope

data class AggCategory(
    val slug: String,
    val title: String,
    val boxart: String?,
    val videoCount: Int,
)

/**
 * In-Memory-Cache, damit Kategorien nicht bei jedem Besuch neu
 * aggregiert werden muessen (die API bietet keine Kategorien-Liste –
 * wir sammeln sie aus den Kapiteln der Videos).
 */
object CategoryCache {
    var entries: List<AggCategory>? = null
    var complete: Boolean = false
}

@Composable
fun CategoriesScreen(
    onOpenCategory: (slug: String, title: String) -> Unit,
    onOpenVideo: (Video) -> Unit,
) {
    var categories by remember { mutableStateOf(CategoryCache.entries) }
    var progress by remember { mutableStateOf(if (CategoryCache.complete) 100 else 0) }

    LaunchedEffect(Unit) {
        if (CategoryCache.entries != null) return@LaunchedEffect
        val collected = LinkedHashMap<String, AggCategory>()
        try {
            supervisorScope {
                // Erst die Gesamtseitenzahl ermitteln, dann in Chunk parallel laden
                val first = GronkhApi.search(query = null, page = 1)
                mergePage(first, collected)
                categories = collected.values.sortedByDescending { it.videoCount }
                val lastPage = first.meta.lastPage.coerceAtMost(40)
                chunkedPages(2..lastPage, chunkSize = 8).forEach { chunk ->
                    chunk.map { page ->
                        async {
                            runCatching { GronkhApi.search(query = null, page = page) }
                                .onSuccess { mergePage(it, collected) }
                        }
                    }.awaitAll()
                    categories = collected.values.sortedByDescending { it.videoCount }
                    progress = ((chunk.max() + 1) * 100 / lastPage).coerceAtMost(100)
                }
                CategoryCache.entries = collected.values.sortedByDescending { it.videoCount }
                CategoryCache.complete = true
            }
        } catch (e: Exception) {
            // Bei Fehlern zeigen wir, was bisher gesammelt wurde
            if (collected.isNotEmpty()) {
                CategoryCache.entries = collected.values.sortedByDescending { it.videoCount }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(top = 24.dp)) {
        Text(
            text = "Kategorien",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Text(
            text = if (progress in 1..99) "Sammle Kategorien … $progress%" else "aus den Kapiteln der Videos",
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
                columns = GridCells.Fixed(6),
                contentPadding = PaddingValues(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(list, key = { it.slug }) { category ->
                    Card(
                        onClick = { onOpenCategory(category.slug, category.title) },
                        scale = CardDefaults.scale(focusedScale = 1.06f),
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

private fun mergePage(paged: dev.hans.gronkhtv.data.model.PagedVideos, into: LinkedHashMap<String, AggCategory>) {
    paged.data.forEach { video ->
        val slugs = video.chapters.mapNotNull { chapter ->
            chapter.category?.takeIf { it.slug.isNotBlank() && it.title.isNotBlank() }
        }.distinctBy { it.slug }
        slugs.forEach { category ->
            val existing = into[category.slug]
            into[category.slug] = AggCategory(
                slug = category.slug,
                title = category.title,
                boxart = existing?.boxart ?: category.urls.boxarts?.lg ?: category.urls.boxarts?.md,
                videoCount = (existing?.videoCount ?: 0) + 1,
            )
        }
    }
}

private fun chunkedPages(range: IntRange, chunkSize: Int): List<List<Int>> =
    range.chunked(chunkSize)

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
