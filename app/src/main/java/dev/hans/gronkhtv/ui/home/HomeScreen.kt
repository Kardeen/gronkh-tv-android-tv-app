package dev.hans.gronkhtv.ui.home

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import dev.hans.gronkhtv.data.AuthStore
import dev.hans.gronkhtv.data.ProgressEntry
import dev.hans.gronkhtv.data.ProgressStore
import dev.hans.gronkhtv.data.api.DiscoveryKind
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.Video
import dev.hans.gronkhtv.ui.components.ErrorBox
import dev.hans.gronkhtv.ui.components.VideoCard
import dev.hans.gronkhtv.ui.theme.GronkhGreen
import dev.hans.gronkhtv.util.formatDuration
import dev.hans.gronkhtv.util.shortName
import kotlinx.coroutines.launch

private data class HomeUiState(
    val newest: List<Video>? = null,
    val hot: List<Video>? = null,
    val random: List<Video>? = null,
    val error: String? = null,
)

@Composable
fun HomeScreen(
    onOpenAll: () -> Unit,
    onOpenVideothek: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenVideo: (Video) -> Unit,
    onPlayVideo: (uuid: String, episode: Int, startMs: Long) -> Unit,
    progressStore: ProgressStore,
    authStore: AuthStore,
) {
    var state by remember { mutableStateOf(HomeUiState()) }
    var resumeEntries by remember { mutableStateOf<List<ProgressEntry>>(emptyList()) }
    val scope = rememberCoroutineScope()

    suspend fun loadAll() {
        try {
            state = HomeUiState()
            val newest = GronkhApi.discovery(DiscoveryKind.NEWEST)
            val hot = GronkhApi.discovery(DiscoveryKind.HOT)
            val random = GronkhApi.discovery(DiscoveryKind.RANDOM)
            state = HomeUiState(newest = newest, hot = hot, random = random)
        } catch (e: Exception) {
            state = HomeUiState(error = e.message ?: "Unbekannter Fehler")
        }
    }

    LaunchedEffect(Unit) {
        resumeEntries = progressStore.all().filter { it.isResumable }
        loadAll()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 24.dp),
    ) {
        item {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "GRONKH.TV",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(16.dp))
                Button(onClick = onOpenAll) { Text("Alle Streams") }
                Button(onClick = onOpenVideothek) { Text("Videothek") }
                Button(onClick = onOpenSearch) { Text("Suche") }
                Button(onClick = onOpenCategories) { Text("Kategorien") }
                Button(onClick = onOpenHistory) { Text("Verlauf") }
                // Konto-Einstieg in der Leiste (ohne eigenen Einstellungs-
                // Reiter): ausgeloggt zum Anmelde-Screen, eingeloggt zur
                // Konto-Verwaltung (Abmelden liegt dort). Nutzername auf
                // 10 Zeichen gekuerzt, damit lange Namen die Leiste nicht
                // umbrechen; maxLines=1 ist der Fallback fuer schmale Screens.
                Button(onClick = onOpenAccount) {
                    val name = authStore.account?.displayname
                    Text(
                        text = if (name != null) shortName(name) else "Anmelden",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (state.error != null && state.newest == null) {
            item {
                ErrorBox(
                    message = "Verbindung zu gronkh.tv fehlgeschlagen:\n${state.error}",
                    onRetry = { scope.launch { loadAll() } },
                )
            }
        } else {
            if (resumeEntries.isNotEmpty()) {
                item { ResumeRow(entries = resumeEntries, onPlay = onPlayVideo) }
            }
            when (val newest = state.newest) {
                null -> item { SectionLoading("Neueste Videos") }
                else -> item { VideoRow(title = "Neueste Videos", videos = newest, onOpenVideo) }
            }
            when (val hot = state.hot) {
                null -> item { SectionLoading("Beliebt") }
                else -> item { VideoRow(title = "Beliebt", videos = hot, onOpenVideo) }
            }
            when (val random = state.random) {
                null -> item { SectionLoading("Zufällig") }
                else -> item { VideoRow(title = "Zufällig", videos = random, onOpenVideo) }
            }
        }
    }
}

@Composable
private fun SectionLoading(label: String) {
    Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Lade …",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 24.dp),
        )
    }
}

@Composable
private fun VideoRow(title: String, videos: List<Video>, onOpenVideo: (Video) -> Unit) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            items(videos, key = { it.id }) { video ->
                VideoCard(
                    video = video,
                    onClick = { onOpenVideo(video) },
                    modifier = Modifier.width(250.dp),
                )
            }
        }
    }
}

@Composable
private fun ResumeRow(
    entries: List<ProgressEntry>,
    onPlay: (uuid: String, episode: Int, startMs: Long) -> Unit,
) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(
            text = "Fortsetzen",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            items(entries, key = { it.episode }) { entry ->
                Card(
                    onClick = { onPlay(entry.uuid, entry.episode, entry.positionSec * 1000) },
                    modifier = Modifier.width(250.dp),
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
                            AsyncImage(
                                model = entry.thumbnail,
                                contentDescription = entry.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                            )
                            val fraction = if (entry.durationSec > 0)
                                (entry.positionSec.toFloat() / entry.durationSec).coerceIn(0f, 1f)
                            else 0f
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .background(Color.Black.copy(alpha = 0.6f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .height(4.dp)
                                        .background(GronkhGreen)
                                )
                            }
                        }
                        Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Weiter bei ${formatDuration(entry.positionSec)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
