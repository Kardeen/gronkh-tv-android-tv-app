package dev.hans.gronkhtv.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import dev.hans.gronkhtv.data.ProgressStore
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.Chapter
import dev.hans.gronkhtv.data.model.Video
import dev.hans.gronkhtv.ui.components.ErrorBox
import dev.hans.gronkhtv.ui.components.LoadingBox
import dev.hans.gronkhtv.ui.theme.GronkhGreen
import dev.hans.gronkhtv.util.bigThumbnailUrl
import dev.hans.gronkhtv.util.formatDate
import dev.hans.gronkhtv.util.formatDuration
import dev.hans.gronkhtv.util.formatViews

@Composable
fun DetailScreen(
    uuid: String,
    progressStore: ProgressStore,
    onPlay: (video: Video, startMs: Long, fromStart: Boolean) -> Unit,
    onOpenCategory: (slug: String, title: String) -> Unit,
) {
    var video by remember { mutableStateOf<Video?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var resumePositionSec by remember { mutableStateOf(0L) }
    var thumbUrl by remember(video?.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(uuid) {
        try {
            val loaded = GronkhApi.videoByUuid(uuid)
            video = loaded
            thumbUrl = bigThumbnailUrl(loaded.urls.thumbnail)
            val entry = progressStore.get(loaded.episode)
            if (entry?.isResumable == true) resumePositionSec = entry.positionSec
        } catch (e: Exception) {
            error = e.message ?: "Unbekannter Fehler"
        }
    }

    val v = video
    when {
        error != null -> ErrorBox(message = "Fehler beim Laden:\n$error", onRetry = { error = null; video = null })
        v == null -> LoadingBox(label = "Lade Video …")
        else -> Row(modifier = Modifier.fillMaxSize().padding(24.dp)) {
            // Linke Spalte: Vorschaubild + Abspielen
            Column(
                modifier = Modifier.width(430.dp).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    AsyncImage(
                        model = thumbUrl ?: v.urls.thumbnail,
                        contentDescription = v.title,
                        contentScale = ContentScale.Crop,
                        onState = { state ->
                            if (state is AsyncImagePainter.State.Error && thumbUrl != v.urls.thumbnail) {
                                thumbUrl = v.urls.thumbnail
                            }
                        },
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                    )
                    if (resumePositionSec > 0) {
                        val fraction = if (v.meta.duration > 0)
                            (resumePositionSec.toFloat() / v.meta.duration).coerceIn(0f, 1f) else 0f
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.6f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(4.dp)
                                    .background(GronkhGreen),
                            )
                        }
                    }
                }

                val playFocus = remember { FocusRequester() }
                if (resumePositionSec > 0) {
                    Button(
                        onClick = { onPlay(v, resumePositionSec * 1000, false) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(playFocus),
                    ) {
                        Text("Fortsetzen ab ${formatDuration(resumePositionSec)}")
                    }
                    OutlinedButton(
                        onClick = { onPlay(v, 0L, true) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Von vorn abspielen") }
                } else {
                    Button(
                        onClick = { onPlay(v, 0L, true) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(playFocus),
                    ) { Text("Abspielen") }
                }
                LaunchedEffect(v.id) { playFocus.requestFocus() }
            }

            Spacer(Modifier.width(24.dp))

            // Rechte Spalte: Infos + Kapitel
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        text = v.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            "Episode ${v.episode}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            formatDate(v.createdAt),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            formatDuration(v.meta.duration),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${formatViews(v.views)} Aufrufe",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (v.description != null) {
                    item {
                        Text(
                            text = v.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (v.tags.isNotEmpty()) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(v.tags) { tag ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = tag.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                if (v.chapters.isNotEmpty()) {
                    item {
                        Text(
                            text = "Kapitel",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(v.chapters, key = { it.id.ifEmpty { "${it.startOffset}" } }) { chapter ->
                        ChapterRow(chapter = chapter) {
                            onPlay(v, chapter.startOffset * 1000, true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterRow(chapter: Chapter, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        scale = CardDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = formatDuration(chapter.startOffset),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(70.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = chapter.title
                        ?: chapter.category?.title
                        ?: "Kapitel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (chapter.title != null && chapter.category != null) {
                    Text(
                        text = chapter.category.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            chapter.category?.urls?.boxarts?.md?.let { boxart ->
                AsyncImage(
                    model = boxart,
                    contentDescription = chapter.category.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(36.dp)
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(4.dp)),
                )
            }
        }
    }
}
