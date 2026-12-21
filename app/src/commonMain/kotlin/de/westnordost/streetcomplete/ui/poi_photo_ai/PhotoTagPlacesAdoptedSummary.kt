package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.poi_photo_ai_places_adopted_header
import org.jetbrains.compose.resources.stringResource

@Composable
fun PhotoTagPlacesAdoptedSummary(
    adoptedTags: Map<String, String>,
    modifier: Modifier = Modifier,
) {
    if (adoptedTags.isEmpty()) return
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(Res.string.poi_photo_ai_places_adopted_header), style = MaterialTheme.typography.subtitle2)
        val mono = MaterialTheme.typography.body2.copy(fontFamily = FontFamily.Monospace)
        adoptedTags.toSortedMap().forEach { (key, value) ->
            Text("$key=$value", style = mono, modifier = Modifier.padding(top = 2.dp))
        }
    }
}