package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.testutils.node
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhotoTagReviewChoicesTest {
    private val featureDictionary = FeatureDictionary.create(
        fileSystem = SystemFileSystem,
        presetsBasePath = "src/commonMain/composeResources/files/osmfeatures/default",
        brandPresetsBasePath = "src/commonMain/composeResources/files/osmfeatures/brands",
    )
    private val engine = PhotoTagProposalEngine(featureDictionary)

    @Test fun userCanUntickDefaultCertainRow() {
        val base = emptyMap<String, String>()
        val proposals = listOf(proposalRow("website", null, "https://x.example"))
        val id = photoTagRowId("website", null, "https://x.example")
        val review = reviewPhotoTags(
            emptyMap(), base, proposals, false, mapOf(id to false), featureDictionary, isNewPlace = true,
        )
        val row = review.rows.single { it.key == "website" }
        assertTrue(row.enabled)
        assertFalse(row.ticked)
        assertFalse("website" in review.result)
    }

    @Test fun uncertainRowsStayUntickedByDefaultRegardlessOfTaginfo() {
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
        val proposals = engine.buildProposals(response, 0, emptyMap()).rows
        val review = reviewPhotoTags(
            emptyMap(), emptyMap(), proposals, false, emptyMap(), featureDictionary, isNewPlace = true,
        )
        val uncertain = review.uncertainRows.single { it.key == "cuisine" }
        assertFalse(uncertain.ticked)
        assertFalse("cuisine" in review.result)
    }

    @Test fun rowsStayEnabledWhileSuccessorQuestionOpen() {
        val target = node(1, tags = mapOf("shop" to "supermarket", "brand" to "ALDI", "name" to "ALDI"), pos = LatLon(0.0, 0.0))
        val response = PhotoTagResponse(
            pois = listOf(
                PhotoTagPoi(
                    business = "LIDL",
                    tags = listOf(
                        PhotoTagSuggestion("LIDL", "shop", "supermarket", "observed", "clear"),
                        PhotoTagSuggestion("LIDL", "brand", "LIDL", "observed", "clear"),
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
            recognizedBusiness = "LIDL",
            countryCode = "DE",
        )
        assertFalse(review.canSave)
        assertTrue((review.rows + review.uncertainRows).all { it.enabled })
    }

    private fun proposalRow(key: String, existing: String?, value: String) = PhotoTagProposalRow(
        id = "$key-$value",
        key = key,
        value = value,
        existingValue = existing,
        basis = "observed",
        legibility = "clear",
        evidence = value,
        note = "",
        enabled = true,
        selectedByDefault = true,
        blockReason = null,
        conflictGroup = null,
        evidenceWarning = false,
        presetWarning = false,
        nsiDerived = false,
    )
}