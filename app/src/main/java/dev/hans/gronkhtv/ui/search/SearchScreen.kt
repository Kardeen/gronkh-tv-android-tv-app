package dev.hans.gronkhtv.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.Video
import dev.hans.gronkhtv.ui.categories.AggCategory
import dev.hans.gronkhtv.ui.categories.CategoryAggregator
import dev.hans.gronkhtv.ui.categories.CategoryCache
import dev.hans.gronkhtv.ui.components.PaginatedVideoGrid

private val KEYBOARD_ROWS = listOf(
    listOf("A", "B", "C", "D", "E", "F", "G"),
    listOf("H", "I", "J", "K", "L", "M", "N"),
    listOf("O", "P", "Q", "R", "S", "T", "U"),
    listOf("V", "W", "X", "Y", "Z", "Ä", "Ö"),
    listOf("Ü", "0", "1", "2", "3", "4", "5"),
    listOf("6", "7", "8", "9", "␣", "⌫", "✕"),
)

/**
 * Suche mit On-Screen-Keyboard – TV-Fernbedienungen haben keine Buchstaben,
 * daher tippt man hier per D-Pad.
 */
@Composable
fun SearchScreen(
    onOpenVideo: (Video) -> Unit,
    onOpenCategory: (slug: String, title: String) -> Unit = { _, _ -> },
) {
    var query by rememberSaveable { mutableStateOf("") }
    var categories by remember { mutableStateOf(CategoryCache.entries) }

    // Teilt sich mit dem Kategorien-Screen dieselbe Auslesung (Mutex + Cache)
    LaunchedEffect(Unit) {
        CategoryAggregator.collect { entries, _ -> categories = entries }
    }

    val matches = remember(query, categories) {
        val q = query.trim()
        if (q.isEmpty()) emptyList()
        else categories
            .orEmpty()
            .filter { it.title.contains(q, ignoreCase = true) }
            .take(5)
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(modifier = Modifier.fillMaxSize().padding(top = 24.dp)) {
            Column(
                modifier = Modifier
                    .width(430.dp)
                    .fillMaxHeight()
                    .padding(start = 24.dp, end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Suche",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    Text(
                        text = query.ifEmpty { "… per D-Pad tippen" },
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = if (query.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        modifier = Modifier.padding(12.dp),
                    )
                }
                KEYBOARD_ROWS.forEach { rowKeys ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowKeys.forEach { keyChar ->
                            OutlinedButton(
                                onClick = {
                                    when (keyChar) {
                                        "⌫" -> if (query.isNotEmpty()) query = query.dropLast(1)
                                        "✕" -> query = ""
                                        "␣" -> query = query + " "
                                        else -> query = query + keyChar
                                    }
                                },
                                modifier = Modifier.weight(1f).height(42.dp),
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text(
                                    text = keyChar,
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CategoryRow(
                    matches = matches,
                    onOpenCategory = onOpenCategory,
                    loading = query.trim().isNotEmpty() && CategoryCache.entries == null,
                )
                PaginatedVideoGrid(
                    loaderKey = query.trim(),
                    loader = { page -> GronkhApi.search(query = query.trim(), page = page) },
                    onVideoClick = onOpenVideo,
                    columns = 2,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Passende Kategorien zur aktuellen Suche als Reihe ueber dem Video-Grid:
 * Auswahl fuehrt auf die Kategorie-Seite mit allen VODs dieser Kategorie.
 */
@Composable
private fun CategoryRow(
    matches: List<AggCategory>,
    onOpenCategory: (slug: String, title: String) -> Unit,
    loading: Boolean,
) {
    if (matches.isEmpty() && !loading) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = if (loading) "Sammle Kategorien …" else "Passende Kategorien",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp),
        ) {
            items(matches) { category ->
                Card(
                    onClick = { onOpenCategory(category.slug, category.title) },
                    scale = CardDefaults.scale(focusedScale = 1.06f),
                    modifier = Modifier.width(80.dp),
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
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        )
                        Text(
                            text = "${category.videoCount} Videos",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        )
                    }
                }
            }
        }
    }
}
