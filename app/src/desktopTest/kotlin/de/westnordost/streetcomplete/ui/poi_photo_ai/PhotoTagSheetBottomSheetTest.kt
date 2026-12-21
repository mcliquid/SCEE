package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.data.osm.mapdata.ElementKey
import de.westnordost.streetcomplete.data.osm.mapdata.ElementType
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagCandidateTier
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPlaceCandidate
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagReview
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagReviewRow
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagReviewRowKind
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetLoadState
import de.westnordost.streetcomplete.ui.common.bottom_sheet.BottomSheetFormScaffold
import de.westnordost.streetcomplete.ui.common.bottom_sheet.BottomSheetState
import org.junit.Rule
import org.junit.Test

/** Regression for nested verticalScroll inside [BottomSheetFormScaffold] (GH-78 N1). */
class PhotoTagSheetBottomSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `target sheet composes and scrolls inside bottom sheet scaffold`() {
        val candidate = PhotoTagPlaceCandidate(
            key = ElementKey(ElementType.NODE, 1L),
            label = "Tea house",
            tags = mapOf("shop" to "tea"),
            position = LatLon(0.0, 0.0),
            tier = PhotoTagCandidateTier.Exact,
            distanceToAnchorMeters = 12.0,
        )
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(360.dp, 640.dp)) {
                    BottomSheetFormScaffold(
                        onDismissRequest = {},
                        modifier = Modifier.fillMaxSize(),
                        initialState = BottomSheetState.Expanded,
                        header = { Text("Photo tags") },
                        content = {
                            PhotoTagTargetSheet(
                                summary = "Teehaus Lindenblatt",
                                candidates = listOf(candidate),
                                loadState = PhotoTagTargetLoadState.Ready,
                                showAddressSearch = false,
                                onSelectCandidate = {},
                                onCreateNew = {},
                                onSearchAddress = {},
                                onRetryDownload = {},
                            )
                        },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Photo tags").assertIsDisplayed()
        compose.onNodeWithText("Teehaus Lindenblatt").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Tea house", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun `review sheet composes and scrolls long proposal list in bottom sheet scaffold`() {
        val rows = (0 until 40).map { i ->
            PhotoTagReviewRow(
                id = "hours-$i",
                key = "description",
                oldValue = null,
                newValue = "Line $i",
                kind = PhotoTagReviewRowKind.New,
                uncertain = false,
                ticked = true,
                enabled = true,
            )
        }
        val review = PhotoTagReview(
            rows = rows,
            uncertainRows = emptyList(),
            removedByReplacement = emptyList(),
            unusableKeys = emptySet(),
            result = rows.associate { it.key to it.newValue },
            canSave = true,
            replacePlace = false,
        )
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(360.dp, 640.dp)) {
                    BottomSheetFormScaffold(
                        onDismissRequest = {},
                        modifier = Modifier.fillMaxSize(),
                        initialState = BottomSheetState.Expanded,
                        header = { Text("Photo tags") },
                        content = {
                            PhotoTagReviewSheet(
                                review = review,
                                targetLabel = "Test shop",
                                showEditorApply = false,
                                showSuccessorChoice = false,
                                successorAnswer = null,
                                onReplaceAnswer = {},
                                onToggleRow = { _, _ -> },
                                onOpenTagsEditor = {},
                                onSave = {},
                            )
                        },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Test shop").assertIsDisplayed()
        compose.onNodeWithText("Line 0", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Line 39", substring = true).performScrollTo().assertIsDisplayed()
    }
}