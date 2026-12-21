package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Button
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagCandidateTier
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPlaceCandidate
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetLoadState
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.poi_photo_ai_map_target_create
import de.westnordost.streetcomplete.resources.poi_photo_ai_map_target_header
import de.westnordost.streetcomplete.resources.poi_photo_ai_map_target_search_address
import de.westnordost.streetcomplete.resources.poi_photo_ai_target_same_address
import de.westnordost.streetcomplete.resources.poi_photo_ai_target_summary
import de.westnordost.streetcomplete.resources.poi_photo_ai_tiles_loading
import de.westnordost.streetcomplete.resources.route_quests_retry
import org.jetbrains.compose.resources.stringResource

@Composable
fun PhotoTagTargetSheet(
    summary: String,
    recognizedAddress: String? = null,
    candidates: List<PhotoTagPlaceCandidate>,
    loadState: PhotoTagTargetLoadState,
    showAddressSearch: Boolean,
    onSelectCandidate: (PhotoTagPlaceCandidate) -> Unit,
    onCreateNew: () -> Unit,
    onSearchAddress: () -> Unit,
    onRetryDownload: () -> Unit,
    canCreateNew: Boolean = true,
    placementActive: Boolean = false,
    onConfirmPlacement: (() -> Unit)? = null,
    downloadErrorText: String? = null,
    placementRejectText: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (summary.isNotBlank()) {
            Text(summary, style = MaterialTheme.typography.subtitle1)
        }
        recognizedAddress?.let {
            Text(it, style = MaterialTheme.typography.body2)
        }
        Text(stringResource(Res.string.poi_photo_ai_map_target_header), style = MaterialTheme.typography.subtitle1)
        when (loadState) {
            PhotoTagTargetLoadState.LoadingTiles -> {
                CircularProgressIndicator()
                Text(stringResource(Res.string.poi_photo_ai_tiles_loading))
            }
            PhotoTagTargetLoadState.NeedsPhoton -> {
                if (!showAddressSearch) {
                    Text(stringResource(Res.string.poi_photo_ai_map_target_search_address))
                }
            }
            PhotoTagTargetLoadState.Error -> {
                Text(
                    downloadErrorText ?: stringResource(Res.string.poi_photo_ai_target_download_error),
                    color = MaterialTheme.colors.error,
                )
                TextButton(onClick = onRetryDownload) { Text(stringResource(Res.string.route_quests_retry)) }
            }
            PhotoTagTargetLoadState.Ready -> {
                candidates.take(6).forEach { c ->
                    Button(onClick = { onSelectCandidate(c) }, modifier = Modifier.fillMaxWidth()) {
                        val suffix = when (c.tier) {
                            PhotoTagCandidateTier.SameAddress -> stringResource(Res.string.poi_photo_ai_target_same_address)
                            else -> ""
                        }
                        val dist = " · ${c.distanceToAnchorMeters.toInt()} m"
                        Text(c.label + dist + if (suffix.isNotEmpty()) " · $suffix" else "")
                    }
                }
            }
        }
        if (showAddressSearch) {
            TextButton(onClick = onSearchAddress, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.poi_photo_ai_map_target_search_address))
            }
        }
        placementRejectText?.let {
            Text(it, color = MaterialTheme.colors.error)
        }
        if (placementActive && onConfirmPlacement != null) {
            Button(onClick = onConfirmPlacement, modifier = Modifier.fillMaxWidth().testTag("photo_tag_confirm_placement")) {
                Text(stringResource(Res.string.poi_photo_ai_placement_confirm))
            }
        } else if (canCreateNew) {
            Button(onClick = onCreateNew, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.poi_photo_ai_map_target_create))
            }
        }
    }
}