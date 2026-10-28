package dev.hans.gronkhtv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.hans.gronkhtv.data.model.Video
import java.util.Locale

fun Video.categoryTitles(): List<String> = chapters
    .mapNotNull { it.category }
    .map { it.slug to it.title.trim() }
    .filter { it.second.isNotEmpty() }
    .distinctBy { (slug, title) -> (slug.ifBlank { title }).lowercase(Locale.ROOT) }
    .map { it.second }

@Composable
fun CategoryBadges(categories: List<String>, focused: Boolean) {
    val maxVisible = if (focused) 5 else 2
    val visible = categories.take(maxVisible)
    val remaining = (categories.size - visible.size).coerceAtLeast(0)

    FlowRow(
        maxItemsInEachRow = 2,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
    ) {
        visible.forEach { title -> CategoryBadge(title) }
        if (remaining > 0) CategoryBadge("+$remaining")
    }
}

@Composable
private fun CategoryBadge(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .widthIn(max = 110.dp)
            .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
