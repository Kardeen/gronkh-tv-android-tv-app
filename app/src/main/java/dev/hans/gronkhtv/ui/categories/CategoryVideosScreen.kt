package dev.hans.gronkhtv.ui.categories

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.Video
import dev.hans.gronkhtv.ui.components.PaginatedVideoGrid

@Composable
fun CategoryVideosScreen(
    slug: String,
    title: String,
    onOpenVideo: (Video) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().padding(top = 24.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        PaginatedVideoGrid(
            loaderKey = slug,
            loader = { page -> GronkhApi.categoryVideos(slug = slug, page = page) },
            onVideoClick = onOpenVideo,
        )
    }
}
