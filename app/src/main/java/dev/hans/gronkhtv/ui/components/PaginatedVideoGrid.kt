package dev.hans.gronkhtv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.hans.gronkhtv.data.model.PagedVideos
import dev.hans.gronkhtv.data.model.Video
import kotlinx.coroutines.launch

/**
 * Paginiertes Video-Raster (fuer Alle-Streams, Suche und Kategorie-Videos).
 * Laedt automatisch die naechste Seite, wenn man ans Ende scrollt.
 */
@Composable
fun PaginatedVideoGrid(
    loaderKey: Any?,
    loader: suspend (page: Int) -> PagedVideos,
    onVideoClick: (Video) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 4,
    header: (@Composable () -> Unit)? = null,
) {
    var videos by remember(loaderKey) { mutableStateOf<List<Video>>(emptyList()) }
    var page by remember(loaderKey) { mutableStateOf(0) }
    var lastPage by remember(loaderKey) { mutableStateOf(1) }
    var total by remember(loaderKey) { mutableStateOf(0) }
    var loading by remember(loaderKey) { mutableStateOf(false) }
    var error by remember(loaderKey) { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    suspend fun loadNext() {
        if (loading || page >= lastPage) return
        loading = true
        error = null
        try {
            val next = page + 1
            val paged = loader(next)
            videos = videos + paged.data
            page = next
            lastPage = paged.meta.lastPage
            total = paged.meta.total
        } catch (e: Exception) {
            error = "Fehler beim Laden: ${e.message}"
        } finally {
            loading = false
        }
    }

    fun retry() {
        scope.launch { loadNext() }
    }

    LaunchedEffect(loaderKey) {
        kotlinx.coroutines.delay(250) // Debounce, v. a. fuer die Suche
        loadNext()
    }

    val gridState = rememberLazyGridState()
    val shouldLoadMore by derivedStateOf {
        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        lastVisible >= videos.size - 6
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && !loading && error == null) loadNext()
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (header != null) header()
        if (total > 0) {
            Text(
                text = "$total Videos",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, bottom = 8.dp),
            )
        }
        when {
            videos.isEmpty() && loading -> LoadingBox()
            videos.isEmpty() && error != null ->
                ErrorBox(message = error ?: "Unbekannter Fehler", onRetry = ::retry)
            videos.isEmpty() ->
                Text(
                    text = "Keine Videos gefunden.",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(24.dp),
                )
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(
                    count = videos.size,
                    key = { index -> videos[index].id.ifEmpty { "idx-$index" } },
                ) { index ->
                    val video = videos[index]
                    VideoCard(video = video, onClick = { onVideoClick(video) })
                }
                item(span = { GridItemSpan(columns) }) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            loading -> SimpleSpinner()
                            error != null -> Button(onClick = ::retry) { Text("Erneut versuchen") }
                            page >= lastPage -> Text(
                                "Ende der Liste",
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
