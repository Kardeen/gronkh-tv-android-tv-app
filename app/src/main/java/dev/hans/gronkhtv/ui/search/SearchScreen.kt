package dev.hans.gronkhtv.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.Video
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
fun SearchScreen(onOpenVideo: (Video) -> Unit) {
    var query by remember { mutableStateOf("") }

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
            PaginatedVideoGrid(
                loaderKey = query.trim(),
                loader = { page -> GronkhApi.search(query = query.trim(), page = page) },
                onVideoClick = onOpenVideo,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
