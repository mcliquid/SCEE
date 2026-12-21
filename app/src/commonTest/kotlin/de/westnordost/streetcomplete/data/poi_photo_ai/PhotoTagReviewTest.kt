package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osm.mapdata.Node
import de.westnordost.streetcomplete.testutils.node
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoTagReviewTest {
    private val featureDictionary = FeatureDictionary.create(
        fileSystem = SystemFileSystem,
        presetsBasePath = "src/commonMain/composeResources/files/osmfeatures/default",
        brandPresetsBasePath = "src/commonMain/composeResources/files/osmfeatures/brands",
    )
    private val engine = PhotoTagProposalEngine(featureDictionary)

    @Test fun u02_unrecognizedTagStaysInBase() {
        val base = mapOf("wheelchair" to "yes")
        val response = response(tag("phone", "+49 7544 12345", "observed", "clear"))
        val proposals = engine.buildProposals(response, 0, base).rows
        val review = reviewPhotoTags(emptyMap(), base, proposals, false, emptyMap(), featureDictionary)
        assertEquals("yes", review.result["wheelchair"])
        assertTrue(review.rows.none { it.key == "wheelchair" })
    }

    @Test fun u03_samePhoneNoRow() {
        val base = mapOf("phone" to "+49 7544 123456")
        val response = response(tag("phone", "+497544123456", "observed", "clear"))
        val proposals = engine.buildProposals(response, 0, base).rows
        val review = reviewPhotoTags(base, base, proposals, false, emptyMap(), featureDictionary)
        assertTrue(review.rows.isEmpty())
    }

    @Test fun u04_newAndChangedRowsTicked() {
        val base = mapOf("opening_hours" to "Mo-Fr 08:00-18:00")
        val proposals = listOf(
            proposalRow("website", null, "https://example.com"),
            proposalRow("opening_hours", "Mo-Fr 08:00-18:00", "Mo-Fr 10:00-18:00"),
        )
        val review = reviewPhotoTags(emptyMap(), base, proposals, false, emptyMap(), featureDictionary, isNewPlace = true)
        val visible = review.rows + review.uncertainRows
        assertTrue(visible.size >= 2, visible.toString())
        assertTrue(visible.single { it.key == "website" }.ticked)
        val hours = visible.single { it.key == "opening_hours" }
        assertNotNull(hours.oldValue)
        assertTrue(hours.ticked || hours.uncertain)
    }

    @Test fun u09_ownEditWinsOverProposal() {
        val original = mapOf("name" to "A")
        val base = mapOf("name" to "B")
        val response = response(tag("name", "C", "observed", "clear"))
        val proposals = engine.buildProposals(response, 0, base).rows
        val review = reviewPhotoTags(original, base, proposals, false, emptyMap(), featureDictionary)
        assertEquals("B", review.result["name"])
        val nameRow = (review.rows + review.uncertainRows).find { it.key == "name" }
        if (nameRow != null) assertFalse(nameRow.ticked)
    }

    @Test fun dualSelectedCompatiblePrimariesKept() {
        val base = emptyMap<String, String>()
        val proposals = listOf(
            proposalRow("shop", null, "bakery"),
            proposalRow("amenity", null, "cafe"),
        )
        val review = reviewPhotoTags(
            emptyMap(), base, proposals, false, emptyMap(), featureDictionary, isNewPlace = true,
        )
        assertEquals("bakery", review.result["shop"])
        assertEquals("cafe", review.result["amenity"])
    }

    @Test fun ap7_d3RowHonorsUserChoice() {
        val base = mapOf("amenity" to "cafe", "name" to "Tea")
        val response = response(tag("shop", "tea", "observed", "clear"))
        val proposals = engine.buildProposals(response, 0, base).rows
        val d3Row = reviewPhotoTags(base, base, proposals, false, emptyMap(), featureDictionary)
            .rows.single { it.kind == PhotoTagReviewRowKind.ReplacingPrimary }
        val ticked = reviewPhotoTags(base, base, proposals, false, mapOf(d3Row.id to true), featureDictionary)
        val unticked = reviewPhotoTags(base, base, proposals, false, mapOf(d3Row.id to false), featureDictionary)
        assertFalse("amenity" in ticked.result)
        assertEquals("tea", ticked.result["shop"])
        assertEquals("cafe", unticked.result["amenity"])
        assertFalse("shop" in unticked.result)
    }

    @Test fun ap7_addrChangeNotPreTicked() {
        val base = mapOf("addr:street" to "Hauptstraße", "shop" to "tea")
        val proposals = listOf(
            proposalRow("addr:street", "Hauptstraße", "Münsterstraße"),
        )
        val review = reviewPhotoTags(base, base, proposals, false, emptyMap(), featureDictionary)
        val row = review.rows.single { it.key == "addr:street" }
        assertFalse(row.ticked)
    }

    @Test fun u12_d3ReplacingRowNotTicked() {
        val base = mapOf("amenity" to "cafe", "name" to "Tea")
        val response = response(tag("shop", "tea", "observed", "clear"))
        val proposals = engine.buildProposals(response, 0, base).rows
        val review = reviewPhotoTags(base, base, proposals, false, emptyMap(), featureDictionary)
        val replaceRow = (review.rows + review.uncertainRows).single { it.kind == PhotoTagReviewRowKind.ReplacingPrimary }
        assertFalse(replaceRow.ticked)
        assertTrue(review.result.containsKey("amenity"))
    }

    @Test fun u15_vacantAutoReplace() {
        val vacant = node(1, tags = mapOf("shop" to "vacant", "addr:street" to "Main"))
        val response = response(tag("shop", "tea", "observed", "clear"))
        val proposals = engine.buildProposals(response, 0, vacant.tags).rows
        val review = reviewPhotoTags(vacant.tags, vacant.tags, proposals, null, emptyMap(), featureDictionary, vacant)
        assertEquals(true, review.replacePlace)
    }

    @Test fun u17_nameAndAddressQuestion() {
        val target = node(2, tags = mapOf("shop" to "bakery", "name" to "Kern", "addr:street" to "Haupt", "addr:housenumber" to "1"))
        val response = response(
            tag("name", "Vogt", "observed", "clear"),
            tag("addr:street", "Markt", "observed", "clear"),
            tag("addr:housenumber", "4", "observed", "clear"),
        )
        val proposals = engine.buildProposals(response, 0, target.tags).rows
        val review = reviewPhotoTags(target.tags, target.tags, proposals, null, emptyMap(), featureDictionary, target)
        assertNull(review.replacePlace)
        assertFalse(review.canSave)
    }

    @Test fun u18_shortNameNoQuestion() {
        val target = node(3, tags = mapOf("name" to "Bäckerei Vogt", "shop" to "bakery"))
        val response = response(tag("name", "Vogt", "observed", "clear"))
        val proposals = engine.buildProposals(response, 0, target.tags).rows
        val review = reviewPhotoTags(target.tags, target.tags, proposals, null, emptyMap(), featureDictionary, target)
        assertEquals(false, review.replacePlace)
    }

    @Test fun u19_newWithoutCategoryCannotSave() {
        val response = response(tag("name", "OnlyName", "observed", "clear"))
        val proposals = engine.buildProposals(response, 0, emptyMap()).rows
        val review = reviewPhotoTags(emptyMap(), emptyMap(), proposals, false, emptyMap(), featureDictionary, isNewPlace = true)
        assertFalse(review.canSave)
    }

    @Test fun u21_phoneEvidenceDigits() {
        assertFalse(
            PhotoTagProposalEngine.hasEvidenceMismatch(
                "phone", "+49 7544 000123", "07544 / 000 123", "",
            ),
        )
        assertTrue(
            PhotoTagProposalEngine.hasEvidenceMismatch(
                "phone", "+49 7544 000124", "07544 / 000 123", "",
            ),
        )
    }

    @Test fun n11_replaceToggleRestoresTagMap() {
        val target = node(20, tags = mapOf(
            "shop" to "bakery", "name" to "Kern", "phone" to "+49111", "opening_hours" to "Mo-Fr 08:00-18:00",
        ))
        val base = target.tags
        val response = response(
            tag("shop", "tea", "observed", "clear"),
            tag("name", "Teehaus", "observed", "clear"),
        )
        val proposals = engine.buildProposals(response, 0, base).rows
        val choices = mapOf(proposals.first().id to true)
        val samePlace = reviewPhotoTags(base, base, proposals, false, choices, featureDictionary, target)
        val successor = reviewPhotoTags(base, base, proposals, true, choices, featureDictionary, target)
        val samePlaceAgain = reviewPhotoTags(base, base, proposals, false, choices, featureDictionary, target)
        assertEquals(samePlace.result, samePlaceAgain.result)
        assertTrue(successor.result["phone"] == null || successor.result["phone"] != base["phone"])
        assertEquals("tea", successor.result["shop"])
    }

    @Test fun n11_targetSwapUsesFreshReviewBase() {
        val bakery = node(21, tags = mapOf("shop" to "bakery", "name" to "Kern", "phone" to "+49111"))
        val tea = node(22, tags = mapOf("shop" to "tea", "name" to "Linden", "phone" to "+49222"))
        val response = response(tag("opening_hours", "Mo-Fr 09:00-18:00", "observed", "clear"))
        val proposalsForTea = engine.buildProposals(response, 0, tea.tags).rows
        val reviewTea = reviewPhotoTags(tea.tags, tea.tags, proposalsForTea, false, emptyMap(), featureDictionary, tea)
        val proposalsForBakery = engine.buildProposals(response, 0, bakery.tags).rows
        val reviewBakery = reviewPhotoTags(bakery.tags, bakery.tags, proposalsForBakery, false, emptyMap(), featureDictionary, bakery)
        assertEquals("+49222", reviewTea.result["phone"])
        assertEquals("+49111", reviewBakery.result["phone"])
        assertEquals("tea", reviewTea.result["shop"])
        assertEquals("bakery", reviewBakery.result["shop"])
    }

    @Test fun u20_brandChangeAsksReplace() {
        val target = node(10, tags = mapOf("shop" to "supermarket", "brand" to "ALDI", "name" to "ALDI"))
        val response = response(tag("shop", "supermarket", "observed", "clear"), tag("brand", "LIDL", "observed", "clear"))
        val proposals = engine.buildProposals(response, 0, target.tags).rows
        val decision = photoTagReplacePlaceDecision(null, target.tags, target, proposals, "LIDL", featureDictionary, "DE")
        assertNull(decision)
    }

    @Test fun u42_housenumberRange() {
        assertTrue(photoTagHousenumberEqual("3", "3-5"))
        assertTrue(photoTagHousenumberEqual("3a", "3 A"))
    }

    private fun response(vararg tags: PhotoTagSuggestion) = PhotoTagResponse(
        pois = listOf(PhotoTagPoi(business = "Test", tags = tags.toList())),
    )

    private fun tag(
        key: String,
        value: String,
        basis: String = "observed",
        legibility: String = "clear",
        evidence: String = value,
    ) = PhotoTagSuggestion(evidence, key, value, basis, legibility)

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