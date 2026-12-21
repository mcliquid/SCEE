package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryDelete
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagEntryPersist
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhotoTagReviewApplyTest {
    private val featureDictionary = FeatureDictionary.create(
        fileSystem = SystemFileSystem,
        presetsBasePath = "src/commonMain/composeResources/files/osmfeatures/default",
        brandPresetsBasePath = "src/commonMain/composeResources/files/osmfeatures/brands",
    )
    private val engine = PhotoTagProposalEngine(featureDictionary)

    @Test fun merge_drops_manually_removed_keys_from_element() {
        val original = mapOf("contact:fax" to "+491", "contact:phone" to "+492", "shop" to "bakery")
        val draft = mapOf("contact:phone" to "+492", "shop" to "bakery")
        val result = mapOf("contact:phone" to "+493", "shop" to "bakery")
        val merged = mergePhotoTagReviewOnto(original, draft, result, setOf("contact:fax"))
        assertFalse("contact:fax" in merged)
        assertEquals("+493", merged["contact:phone"])
    }

    @Test fun merge_applies_removals_from_review_base() {
        val base = mapOf("amenity" to "cafe", "shop" to "tea", "note" to "x")
        val result = mapOf("amenity" to "cafe", "note" to "x")
        val merged = mergePhotoTagReviewOnto(base + mapOf("source" to "survey"), base, result)
        assertFalse("shop" in merged)
        assertEquals("x", merged["note"])
        assertEquals("survey", merged["source"])
    }

    @Test fun review_vacant_result_omits_removed_place_tags() {
        val vacant = node(1, tags = mapOf("shop" to "vacant", "addr:street" to "Main", "brand" to "X"))
        val response = response(tag("shop", "tea"))
        val proposals = engine.buildProposals(response, 0, vacant.tags).rows
        val review = reviewPhotoTags(vacant.tags, vacant.tags, proposals, null, emptyMap(), featureDictionary, vacant)
        assertEquals(true, review.replacePlace)
        assertTrue("brand" in review.removedByReplacement)
        assertFalse("brand" in review.result)
        val merged = mergePhotoTagReviewOnto(vacant.tags, vacant.tags, review.result)
        assertEquals("tea", merged["shop"])
        assertFalse("brand" in merged)
    }

    @Test fun successor_removes_obsolete_place_tags() {
        val original = mapOf(
            "disused:shop" to "bakery",
            "old_name" to "Bäckerei Ulmer",
            "check_date" to "2020-01-01",
            "indoor_seating" to "yes",
            "outdoor_seating" to "yes",
            "smoking" to "no",
            "wheelchair:description" to "stufen",
            "addr:street" to "Marktstraße",
            "addr:housenumber" to "8",
            "entrance" to "shop",
        )
        val element = node(10, tags = original)
        val response = response(
            tag("shop", "tea"),
            tag("name", "Teehaus Lindenblatt"),
            tag("opening_hours", "Mo-Fr 09:00-18:00"),
        )
        val proposals = engine.buildProposals(response, 0, original).rows
        val review = reviewPhotoTags(original, original, proposals, null, emptyMap(), featureDictionary, element)
        assertEquals(true, review.replacePlace)
        assertTrue("disused:shop" in review.removedByReplacement)
        assertTrue("old_name" in review.removedByReplacement)
        val merged = mergePhotoTagReviewOnto(element.tags, original, review.result)
        assertEquals(
            mapOf(
                "shop" to "tea",
                "name" to "Teehaus Lindenblatt",
                "opening_hours" to "Mo-Fr 09:00-18:00",
                "addr:street" to "Marktstraße",
                "addr:housenumber" to "8",
                "entrance" to "shop",
            ),
            merged,
        )
    }

    @Test fun replace_keeps_manually_edited_tags() {
        val original = mapOf("disused:shop" to "bakery", "opening_hours" to "old", "addr:street" to "A")
        val base = original + mapOf("opening_hours" to "user-edited")
        val element = node(11, tags = original)
        val response = response(tag("shop", "tea"))
        val proposals = engine.buildProposals(response, 0, base).rows
        val review = reviewPhotoTags(original, base, proposals, null, emptyMap(), featureDictionary, element)
        val merged = mergePhotoTagReviewOnto(element.tags, base, review.result)
        assertEquals("user-edited", merged["opening_hours"])
        assertEquals("tea", merged["shop"])
        assertFalse("disused:shop" in merged)
    }

    @Test fun replace_rejected_keeps_disused_primary() {
        val tags = mapOf("disused:shop" to "bakery", "addr:street" to "S")
        val element = node(12, tags = tags)
        val response = response(tag("shop", "tea"))
        val proposals = engine.buildProposals(response, 0, tags).rows
        val review = reviewPhotoTags(tags, tags, proposals, false, emptyMap(), featureDictionary, element)
        assertEquals(false, review.replacePlace)
        assertTrue("disused:shop" in review.result)
    }

    @Test fun tag_changes_include_deletes_for_map_save() {
        val element = node(2, tags = mapOf("amenity" to "cafe", "shop" to "tea"))
        val base = mapOf("amenity" to "cafe", "shop" to "tea")
        val result = mapOf("amenity" to "cafe")
        val changes = photoTagReviewTagChanges(element.tags, base, result)
        assertTrue(changes.changes.any { it is StringMapEntryDelete && it.key == "shop" })
    }

    @Test fun tag_editor_accept_applies_removals() {
        val draft = TagEditorDraft(mapOf("amenity" to "cafe", "shop" to "tea", "note" to "keep"))
        val base = mapOf("amenity" to "cafe", "shop" to "tea")
        val reviewResult = mapOf("amenity" to "cafe")
        draft.accept(base, reviewResult)
        assertEquals(mapOf("amenity" to "cafe", "note" to "keep"), draft.tags)
    }

    @Test fun rebaseAfterOsUpdateKeepsUserEditsAndNewOsmKeys() {
        val snapshot = mapOf("shop" to "bakery", "name" to "Old")
        val fresh = snapshot + mapOf("phone" to "+49123")
        val draft = mapOf("shop" to "bakery", "name" to "New", "note" to "x")
        val rebased = rebasePhotoTagDraftAfterOsUpdate(snapshot, fresh, draft)
        assertEquals("+49123", rebased["phone"])
        assertEquals("New", rebased["name"])
        assertEquals("x", rebased["note"])
        assertEquals("bakery", rebased["shop"])
    }

    @Test fun rebaseAfterOsUpdateHonorsUserDeletions() {
        val snapshot = mapOf("shop" to "bakery", "phone" to "+491")
        val fresh = snapshot + mapOf("wheelchair" to "yes")
        val draft = mapOf("shop" to "bakery")
        val rebased = rebasePhotoTagDraftAfterOsUpdate(snapshot, fresh, draft)
        assertFalse("phone" in rebased)
        assertEquals("yes", rebased["wheelchair"])
    }

    @Test fun u22_stale_snapshot_detects_concurrent_element_edit() {
        val reviewBaseTags = mapOf("shop" to "bakery", "name" to "Old")
        val freshElementTags = reviewBaseTags + mapOf("phone" to "+49123")
        assertTrue(freshElementTags != reviewBaseTags)
        val result = mapOf("shop" to "bakery", "name" to "New")
        val merged = mergePhotoTagReviewOnto(freshElementTags, reviewBaseTags, result)
        assertEquals("+49123", merged["phone"])
        assertEquals("New", merged["name"])
    }

    @Test fun form_manual_change_wins_over_photo_draft() {
        val reviewBase = mapOf("amenity" to "cafe", "name" to "Testcafe")
        val photoResult = mapOf("amenity" to "cafe", "name" to "AI Name", "opening_hours" to "Mo-Fr 09:00-18:00")
        val formTags = mapOf("amenity" to "cafe", "name" to "User Renamed")
        val saved = mergePhotoTagReviewRespectingForm(formTags, reviewBase, photoResult)
        assertEquals("User Renamed", saved["name"])
        assertEquals("Mo-Fr 09:00-18:00", saved["opening_hours"])
    }

    @Test fun stale_snapshot_detects_osm_tag_change() {
        assertTrue(photoTagOsElementTagsStale(mapOf("shop" to "bakery"), mapOf("shop" to "bakery", "phone" to "1")))
        assertFalse(photoTagOsElementTagsStale(mapOf("a" to "1"), mapOf("a" to "1")))
    }

    @Test fun places_new_save_includes_manual_name_in_review_base() {
        val reviewBase = mapOf("amenity" to "cafe", "name" to "Testcafe")
        val photoResult = mapOf("amenity" to "cafe", "name" to "Testcafe", "opening_hours" to "Mo-Fr 09:00-18:00")
        val formOnly = mapOf("amenity" to "cafe", "name" to "Testcafe")
        val saved = mergePhotoTagReviewOnto(formOnly, reviewBase, photoResult)
        assertEquals("Testcafe", saved["name"])
        assertEquals("Mo-Fr 09:00-18:00", saved["opening_hours"])
    }

    private fun response(vararg tags: PhotoTagSuggestion) = PhotoTagResponse(
        pois = listOf(PhotoTagPoi(business = "Test", location = "", tags = tags.toList())),
    )

    private fun tag(key: String, value: String) =
        PhotoTagSuggestion(value, key, value, "observed", "clear")

    @Test fun supermarketSuccessorKeepsCategoryAndExplicitChoices() {
        val original = mapOf("shop" to "supermarket", "name" to "ALDI", "brand" to "ALDI")
        val element = node(42, tags = original)
        val proposals = engine.buildProposals(response(tag("shop", "supermarket"), tag("name", "LIDL"),
            tag("brand", "LIDL"), tag("website", "https://lidl.example"), tag("phone", "+4930123456")), 0, original).rows
        val choices = mapOf(photoTagRowId("website", null, "https://lidl.example") to false,
            photoTagRowId("phone", null, "+4930123456") to true)
        val entry = PhotoTagEntryPersist(choices = choices).withReplacement(false).withReplacement(true)
        val review = reviewPhotoTags(original, original, proposals, entry.replace, entry.choices, featureDictionary, element)
        assertTrue(review.canSave)
        assertFalse("shop" in review.removedByReplacement)
        val saved = original.toMutableMap()
        photoTagReviewTagChanges(original, original, review.result).applyTo(saved)
        assertEquals(mapOf("shop" to "supermarket", "name" to "LIDL", "brand" to "LIDL", "phone" to "+4930123456"), saved)
        val withoutCategory = reviewPhotoTags(original, original, proposals.filter { it.key != "shop" },
            true, choices, featureDictionary, element)
        assertFalse(withoutCategory.canSave)
    }

    @Test fun categoryChangeShowsExactlyTheAdditionalTagsSaved() {
        val extra = mapOf("phone" to "+4930123456", "addr:city" to "Berlin", "opening_hours" to "24/7")
        val draft = photoTagsAfterCategoryChange(extra + ("shop" to "bakery"), emptyMap())
        val form = mapOf("amenity" to "cafe")
        assertEquals(extra, photoTagPlacesExtraSummaryTags(form, draft, emptyMap()))
        assertEquals(form + extra, mergePhotoTagReviewRespectingForm(form, emptyMap(), draft))
        val previousPreset = mapOf("amenity" to "cafe", "phone" to "+4930123456", "brand" to "Old")
        assertEquals(extra, photoTagsAfterCategoryChange(previousPreset + extra, previousPreset))
        val changed = form + ("phone" to "+4930654321")
        assertEquals(extra - "phone", photoTagPlacesExtraSummaryTags(changed, draft, emptyMap()))
        assertEquals(extra + changed, mergePhotoTagReviewRespectingForm(changed, emptyMap(), draft))
    }
}
