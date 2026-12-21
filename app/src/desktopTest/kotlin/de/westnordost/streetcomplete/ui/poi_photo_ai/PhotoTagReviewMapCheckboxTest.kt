package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagProposalEngine
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagResponse
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPoi
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagSuggestion
import de.westnordost.streetcomplete.data.poi_photo_ai.reviewPhotoTags
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.ui.common.bottom_sheet.BottomSheetFormScaffold
import de.westnordost.streetcomplete.ui.common.bottom_sheet.BottomSheetState
import kotlinx.io.files.SystemFileSystem
import org.junit.Rule
import org.junit.Test

/** GH-78 AP8: MapSurvey review — checkboxes stay interactive while successor choice is open. */
class PhotoTagReviewMapCheckboxTest {
    @get:Rule val compose = createComposeRule()

    private val featureDictionary = FeatureDictionary.create(
        fileSystem = SystemFileSystem,
        presetsBasePath = "src/commonMain/composeResources/files/osmfeatures/default",
        brandPresetsBasePath = "src/commonMain/composeResources/files/osmfeatures/brands",
    )
    private val engine = PhotoTagProposalEngine(featureDictionary)

    @Test fun toggleRowsWhileMapSuccessorQuestionPending() {
        val target = node(42, tags = mapOf("shop" to "supermarket", "brand" to "ALDI", "name" to "ALDI"), pos = LatLon(47.7, 9.1))
        val response = PhotoTagResponse(
            pois = listOf(
                PhotoTagPoi(
                    business = "LIDL",
                    tags = listOf(
                        PhotoTagSuggestion("n", "name", "LIDL Markt", "observed", "clear"),
                        PhotoTagSuggestion("b", "brand", "LIDL", "observed", "clear"),
                        PhotoTagSuggestion("w", "website", "https://lidl.example", "observed", "clear"),
                    ),
                ),
            ),
        )
        val proposals = engine.buildProposals(response, 0, target.tags).rows
        var choices by mutableStateOf(emptyMap<String, Boolean>())
        compose.setContent {
            val review = reviewPhotoTags(
                original = target.tags,
                base = target.tags,
                proposals = proposals,
                replace = null,
                choices = choices,
                featureDictionary = featureDictionary,
                targetElement = target,
                recognizedBusiness = "LIDL",
                countryCode = "DE",
            )
            MaterialTheme {
                Box(Modifier.size(360.dp, 720.dp)) {
                    BottomSheetFormScaffold(
                        onDismissRequest = {},
                        modifier = Modifier.fillMaxSize(),
                        initialState = BottomSheetState.Expanded,
                        header = {},
                        content = {
                            PhotoTagReviewSheet(
                                review = review,
                                targetLabel = "ALDI",
                                showEditorApply = false,
                                showSuccessorChoice = true,
                                successorAnswer = null,
                                onReplaceAnswer = {},
                                onToggleRow = { id, ticked -> choices = choices + (id to ticked) },
                                onOpenTagsEditor = {},
                                onSave = {},
                            )
                        },
                    )
                }
            }
        }
        val websiteRow = engine.buildProposals(response, 0, target.tags).rows.single { it.key == "website" }
        val websiteId = de.westnordost.streetcomplete.data.poi_photo_ai.photoTagRowId(
            "website", null, websiteRow.value,
        )
        val tag = "photo_tag_review_cb_$websiteId"
        compose.onNodeWithTag(tag).assertIsOff().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(tag).assertIsOn().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(tag).assertIsOff()
    }
}