package dev.hans.gronkhtv.ui.browse

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.Video
import dev.hans.gronkhtv.ui.components.PaginatedVideoGrid

@Composable
fun BrowseScreen(onOpenVideo: (Video) -> Unit) {
    var dir by remember { mutableStateOf("desc") }

    Column(modifier = Modifier.fillMaxSize().padding(top = 24.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            Text(
                text = "Alle Streams",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(end = 24.dp),
            )
            OutlinedButton(onClick = { dir = "desc" }) {
                Text(if (dir == "desc") "● Neueste zuerst" else "Neueste zuerst")
            }
            OutlinedButton(onClick = { dir = "asc" }, modifier = Modifier.padding(start = 12.dp)) {
                Text(if (dir == "asc") "● Älteste zuerst" else "Älteste zuerst")
            }
        }
        PaginatedVideoGrid(
            loaderKey = dir,
            loader = { page -> GronkhApi.search(query = null, page = page, dir = dir) },
            onVideoClick = onOpenVideo,
        )
    }
}
