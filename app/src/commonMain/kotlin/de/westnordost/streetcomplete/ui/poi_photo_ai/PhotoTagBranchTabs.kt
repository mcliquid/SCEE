package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.material.ScrollableTabRow
import androidx.compose.material.Tab
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPoi

@Composable
internal fun PhotoTagBranchTabs(
    pois: List<PhotoTagPoi>?,
    selectedIndex: Int,
    saved: (Int) -> Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = pois ?: return
    if (list.size <= 1) return
    val sharedBusiness = list.map { it.business }.distinct().singleOrNull()?.takeIf { it.isNotBlank() }
    ScrollableTabRow(
        selectedTabIndex = selectedIndex,
        modifier = modifier.testTag("photo_tag_branch_tabs"),
    ) {
        list.forEachIndexed { i, poi ->
            val suffix = if (saved(i)) " ✓" else ""
            val label = photoTagBranchTabLabel(poi, i, sharedBusiness) + suffix
            Tab(
                selected = selectedIndex == i,
                enabled = !saved(i),
                onClick = { onSelect(i) },
                text = {
                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
            )
        }
    }
}

internal fun photoTagBranchTabLabel(
    poi: PhotoTagPoi,
    index: Int,
    sharedBusiness: String?,
): String {
    val location = poi.location.trim()
    return when {
        sharedBusiness != null && poi.business.trim() == sharedBusiness ->
            location.ifBlank { "#${index + 1}" }
        else -> {
            val parts = listOf(poi.business, location).map { it.trim() }.filter { it.isNotBlank() }
            parts.joinToString(" · ").ifBlank { "#${index + 1}" }
        }
    }
}