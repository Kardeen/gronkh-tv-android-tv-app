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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.Chapter
import dev.hans.gronkhtv.ui.theme.GronkhGreen
import dev.hans.gronkhtv.util.formatDuration
import kotlin.math.roundToInt

/**
 * Eine Zelle des Sprite-Sheets: ein 16:9-Bildausschnitt zu einem Zeitcode
 * (aus der *_preview.vtt, z. B. alle 75 s eine Zelle).
 */
data class SpriteCue(
    val startMs: Long,
    val endMs: Long,
    val imageUrl: String,
    val x: Int,
    val y: Int,
    val w: Int,
    val h: Int,
)

/**
 * Liest eine *_preview.vtt ein und zerlegt sie in Sprite-Zellen.
 * Format (Beispiel):
 *   00:01:15.000 --> 00:02:30.000
 *   <hash>_sprite.jpg#xywh=160,0,160,90
 * Relative Bildpfade werden auf den VTT-Ordner aufgeloest.
 */
object SpritePreviewIndex {
    suspend fun load(vttUrl: String): List<SpriteCue> =
        parse(GronkhApi.fetchText(vttUrl), vttUrl)

    private fun parse(vtt: String, vttUrl: String): List<SpriteCue> {
        val base = vttUrl.substringBeforeLast('/') + "/"
        val timeRe = Regex("(\\d+):(\\d+):(\\d+)[.,](\\d+)\\s*-->\\s*(\\d+):(\\d+):(\\d+)[.,](\\d+)")
        val rectRe = Regex("#xywh=(\\d+),(\\d+),(\\d+),(\\d+)")
        val cues = ArrayList<SpriteCue>()
        var start = -1L
        vtt.lineSequence().forEach { line ->
            val time = timeRe.find(line)
            if (time != null) {
                start = toMs(
                    time.groupValues[1].toInt(),
                    time.groupValues[2].toInt(),
                    time.groupValues[3].toInt(),
                    time.groupValues[4].toInt(),
                )
                return@forEach
            }
            val rect = rectRe.find(line)
            if (rect != null && start >= 0) {
                val imagePath = line.substringBefore("#").trim().takeIf { it.isNotEmpty() }
                ?: return@forEach
                val imageUrl = if (imagePath.startsWith("http")) imagePath else base + imagePath
                cues.add(
                    SpriteCue(
                        startMs = start,
                        endMs = -1L,
                        imageUrl = imageUrl,
                        x = rect.groupValues[1].toInt(),
                        y = rect.groupValues[2].toInt(),
                        w = rect.groupValues[3].toInt(),
                        h = rect.groupValues[4].toInt(),
                    )
                )
                start = -1
            }
        }
        return cues
    }

    private fun toMs(h: Int, m: Int, s: Int, frac: Int): Long =
        ((h * 3600L + m * 60L + s) * 1000) + frac
}

/** Zelle zum Zeitpunkt heraussuchen (Cues aufsteigend nach startMs). */
fun List<SpriteCue>.cueAt(ms: Long): SpriteCue? = lastOrNull { it.startMs <= ms }

/**
 * Masse des Sprite-Sheets, abgeleitet aus den Zell-Koordinaten, plus
 * Skalierungsfaktor: Das Sheet (z. B. 1600x6200) übersteigt das GPU-Texture-
 * Limit von 4096 px und waere sonst unsichtbar/leer im Overlay. Wir dekodieren
 * es daher passend runter und rechnen die Zell-Koordinaten mit dem Faktor um.
 */
data class SheetDims(val sheetW: Int, val sheetH: Int, val factor: Float)

fun List<SpriteCue>.sheetDims(): SheetDims? {
    if (isEmpty()) return null
    val w = maxOf { it.x + it.w }
    val h = maxOf { it.y + it.h }
    val f = minOf(1f, 4096f / w, 4096f / h)
    return SheetDims(w, h, f)
}

/**
 * Sprite-Sheet einmalig vorladen (Download + Decode in den Cache), damit
 * kurze Spuelfenster nicht jedes Mal den laufenden Download unterbrechen
 * (Overlay wird beim Loslassen disposed -> Coil-Request bricht ab).
 */
fun preloadSpriteSheet(context: android.content.Context, cues: List<SpriteCue>) {
    val dims = cues.sheetDims() ?: return
    val url = cues.firstOrNull()?.imageUrl ?: return
    val w = (dims.sheetW * dims.factor).roundToInt().coerceAtLeast(1)
    val h = (dims.sheetH * dims.factor).roundToInt().coerceAtLeast(1)
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(w, h)
        .build()
    SingletonImageLoader.get(context).enqueue(request)
}

/**
 * Vorschau-Overlay beim Spulen (Taste halten): Sprite-Bild zur Zielposition
 * (falls VTT/Sprites vorhanden), Zielzeit + Aenderung, Kapitelname und ein
 * kompakter Fortschrittsbalken mit Zielmarker.
 */
@Composable
fun ScrubOverlay(
    targetMs: Long,
    direction: Int,
    positionMs: Long,
    durationMs: Long,
    chapters: List<Chapter>,
    cues: List<SpriteCue>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val dims = cues.sheetDims()
        cues.cueAt(targetMs)?.let { cue -> dims?.let { SpriteCell(cue, it) } }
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

/** Einzelnes Sprite-Bild (16:9-Zelle) aus dem Sprite-Sheet. */
@Composable
fun SpriteCell(cue: SpriteCue, dims: SheetDims) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // Zelle auf ~176 dp Breite bringen; Deko-Massstab factor beruecksichtigen
    val cellSourcePx = cue.w * dims.factor
    val scale = (176f * density.density) / cellSourcePx.coerceAtLeast(1f)
    // Grafiken skalieren das DEKODIERTE Bitmap (sheet*factor) -> Box-Groesse
    // ebenfalls mit factor rechnen (sonst laeuft das Bild auÃŸerhalb der Box).
    val cellWdp = ((cue.w * dims.factor * scale) / density.density).dp
    val cellHdp = ((cue.h * dims.factor * scale) / density.density).dp
    val sheetPxW = (dims.sheetW * dims.factor).roundToInt().coerceAtLeast(1)
    val sheetPxH = (dims.sheetH * dims.factor).roundToInt().coerceAtLeast(1)
    Box(
        modifier = Modifier
            .size(width = cellWdp, height = cellHdp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1E2420)),
    ) {
        // Wichtig: Sprite-Sheet voll aufloesen (1600x6300 waere sonst auf die
        // Box-Groesse geskrumpft und die Zell-Koordinaten wuerden nicht passen).
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(cue.imageUrl)
                .size(sheetPxW, sheetPxH)
                .crossfade(false)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.None,
            modifier = Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = -(cue.x * dims.factor * scale)
                translationY = -(cue.y * dims.factor * scale)
            },
        )
    }
}
