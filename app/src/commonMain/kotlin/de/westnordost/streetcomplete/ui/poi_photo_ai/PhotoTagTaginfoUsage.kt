package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagReviewRow
import de.westnordost.streetcomplete.data.poi_photo_ai.TaginfoTagUsageClient
import de.westnordost.streetcomplete.data.poi_photo_ai.TaginfoUsageCount
import de.westnordost.streetcomplete.data.poi_photo_ai.taginfoTagCacheKey
import org.koin.compose.koinInject

@Composable
fun rememberPhotoTagUncertainTaginfoCounts(
    uncertainRows: List<PhotoTagReviewRow>,
    loadKey: String,
    client: TaginfoTagUsageClient = koinInject(),
): Map<String, TaginfoUsageCount> {
    val tags = remember(uncertainRows, loadKey) {
        uncertainRows.map { it.key to it.newValue }
    }
    var counts by remember(loadKey) { mutableStateOf<Map<String, TaginfoUsageCount>>(emptyMap()) }
    LaunchedEffect(loadKey, tags) {
        counts = emptyMap()
        if (tags.isEmpty()) return@LaunchedEffect
        counts = client.usageCounts(tags)
    }
    return counts
}

internal fun taginfoUsageForRow(
    row: PhotoTagReviewRow,
    counts: Map<String, TaginfoUsageCount>,
): TaginfoUsageCount? {
    if (!row.uncertain) return null
    return counts[taginfoTagCacheKey(row.key, row.newValue)]
}