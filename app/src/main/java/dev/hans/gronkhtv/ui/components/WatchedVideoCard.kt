package dev.hans.gronkhtv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import dev.hans.gronkhtv.ui.theme.GronkhGreen
import dev.hans.gronkhtv.util.bigThumbnailUrl
import dev.hans.gronkhtv.util.formatDate
import dev.hans.gronkhtv.util.formatDuration

@Composable
fun WatchedVideoCard(
    title: String,
    thumbnail: String,
    positionSec: Long,
    durationSec: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    lastWatched: String? = null,
    categoryTitle: String? = null,
) {
    Card(onClick = onClick, modifier = modifier.then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier), scale = CardDefaults.scale(focusedScale = 1.06f)) {
        Column {
            var thumbnailUrl by remember(thumbnail) { mutableStateOf(bigThumbnailUrl(thumbnail)) }
            Box(
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                    onState = { state ->
                        if (state is AsyncImagePainter.State.Error && thumbnailUrl != thumbnail) thumbnailUrl = thumbnail
                    },
                )
                categoryTitle?.let { category ->
                    Text(
                        text = category,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                val fraction = if (durationSec > 0) (positionSec.toFloat() / durationSec).coerceIn(0f, 1f) else 0f
                Box(
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(2.dp)),
                ) {
                    Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(GronkhGreen, RoundedCornerShape(2.dp)))
                }
            }
            Column(Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Weiter bei ${formatDuration(positionSec)}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
                lastWatched?.let {
                    Text("Zuletzt am ${formatDate(it)}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
