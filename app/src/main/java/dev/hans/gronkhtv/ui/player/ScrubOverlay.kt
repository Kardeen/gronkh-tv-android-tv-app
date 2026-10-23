package dev.hans.gronkhtv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.hans.gronkhtv.data.model.Chapter
import dev.hans.gronkhtv.ui.theme.GronkhGreen
import dev.hans.gronkhtv.util.formatDuration

/**
 * Spul-Anzeige beim Halten einer Richtungstaste: Zielzeit + Aenderung,
 * Kapitelname und ein kompakter Fortschrittsbalken mit Zielmarker.
 */
@Composable
fun ScrubOverlay(
    targetMs: Long,
    direction: Int,
    positionMs: Long,
    durationMs: Long,
    chapters: List<Chapter>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (direction > 0) "▶" else "◀",
                style = MaterialTheme.typography.titleMedium,
                color = GronkhGreen,
            )
            Text(
                text = formatDuration(targetMs / 1000),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )
            val deltaMs = targetMs - positionMs
            val sign = if (deltaMs >= 0) "+" else "−"
            Text(
                text = "($sign${formatDuration(deltaMs / 1000)})",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
        chapters.lastOrNull { it.startOffset * 1000 <= targetMs }?.let { chapter ->
            Text(
                text = "Kapitel: ${chapter.title ?: chapter.category?.title ?: "—"}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ScrubBar(positionMs = positionMs, targetMs = targetMs, durationMs = durationMs)
    }
}

@Composable
private fun ScrubBar(
    positionMs: Long,
    targetMs: Long,
    durationMs: Long,
) {
    BoxWithConstraints(modifier = Modifier.width(230.dp)) {
        val barWidth = maxWidth
        val posFraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        val targetFraction = if (durationMs > 0) (targetMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        // Track
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .height(5.dp)
                .background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(2.dp))
        )
        // Bereits gesehen
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(posFraction)
                .height(5.dp)
                .background(Color.White.copy(alpha = 0.45f), RoundedCornerShape(2.dp))
        )
        // Zielmarker
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = barWidth * targetFraction)
                .width(3.dp)
                .height(15.dp)
                .background(GronkhGreen, RoundedCornerShape(2.dp))
        )
    }
}
