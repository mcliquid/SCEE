package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagResponse
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPoi
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagProposalEngine
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagSuggestion
import de.westnordost.streetcomplete.data.poi_photo_ai.TaginfoUsageCount
import de.westnordost.streetcomplete.data.poi_photo_ai.reviewPhotoTags
import de.westnordost.streetcomplete.data.poi_photo_ai.taginfoTagCacheKey
import de.westnordost.streetcomplete.testutils.node
import kotlinx.io.files.SystemFileSystem
import org.junit.Rule
import org.junit.Test

class PhotoTagReviewTaginfoTest {
    @get:Rule val compose = createComposeRule()

    private val featureDictionary = FeatureDictionary.create(
        fileSystem = SystemFileSystem,
        presetsBasePath = "src/commonMain/composeResources/files/osmfeatures/default",
        brandPresetsBasePath = "src/commonMain/composeResources/files/osmfeatures/brands",
    )
    private val engine = PhotoTagProposalEngine(featureDictionary)

    @Test fun showsUsageCaptionForUncertainEligibleRowOnly() {
        val target = node(1, tags = mapOf("shop" to "supermarket"), pos = LatLon(47.0, 9.0))
        val response = PhotoTagResponse(
            pois = listOf(
                PhotoTagPoi(
                    business = "X",
                    tags = listOf(
                        PhotoTagSuggestion("x", "cuisine", "italian", "inferred", "clear", ""),
                    ),
                ),
            ),
        )
        val proposals = engine.buildProposals(response, 0, target.tags).rows
        val review = reviewPhotoTags(
            original = target.tags,
            base = target.tags,
            proposals = proposals,
            replace = null,
            choices = emptyMap(),
            featureDictionary = featureDictionary,
            targetElement = target,
            isNewPlace = false,
        )
        val row = review.uncertainRows.single { it.key == "cuisine" }
        val counts = mapOf(taginfoTagCacheKey("cuisine", "italian") to TaginfoUsageCount.Known(1284))
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(400.dp, 600.dp)) {
                    PhotoTagReviewSheet(
                        review = review,
                        targetLabel = null,
                        showEditorApply = false,
                        showSuccessorChoice = false,
                        successorAnswer = null,
                        onReplaceAnswer = {},
                        onToggleRow = { _, _ -> },
                        onOpenTagsEditor = {},
                        onSave = {},
                        uncertainTaginfoCounts = counts,
                    )
                }
            }
        }
        compose.onNodeWithTag("photo_tag_taginfo_${row.id}").assertIsDisplayed()
    }
}