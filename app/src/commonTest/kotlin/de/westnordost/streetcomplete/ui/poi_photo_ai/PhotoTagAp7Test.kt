package de.westnordost.streetcomplete.ui.poi_photo_ai

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagAnalyzeError
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagAnalyzeException
import de.westnordost.streetcomplete.data.osm.mapdata.ElementKey
import de.westnordost.streetcomplete.data.osm.mapdata.ElementType
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPoi
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagResponse
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagPlacesExtraSummaryTags
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_error_invalid
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_error_server
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoTagAp7Test {
    @Test fun branchSwitchFromReviewWithoutTargetOpensTargetStep() {
        val session = PhotoTagSession()
        session.step = PhotoTagFlowStep.Review
        session.poiIndex = 0
        session.entries[1] = PhotoTagEntryPersist(targetResolved = false)
        photoTagSelectBranch(session, 1, mapSurvey = true)
        assertEquals(1, session.poiIndex)
        assertEquals(PhotoTagFlowStep.Target, session.step)
    }

    @Test fun branchSwitchKeepsResolvedTargetOnReview() {
        val session = PhotoTagSession()
        session.step = PhotoTagFlowStep.Review
        session.entries[1] = PhotoTagEntryPersist(targetResolved = true)
        photoTagSelectBranch(session, 1, mapSurvey = true)
        assertEquals(PhotoTagFlowStep.Review, session.step)
    }

    @Test fun newPinRequiresExplicitResolvedTarget() {
        assertNull(photoTagNewPinForEntry(PhotoTagEntryPersist(newPinLat = 1.0, newPinLon = 2.0, targetResolved = false)))
        assertEquals(
            LatLon(1.0, 2.0),
            photoTagNewPinForEntry(PhotoTagEntryPersist(newPinLat = 1.0, newPinLon = 2.0, targetResolved = true)),
        )
    }

    @Test fun mapClickConsumedOnlyOnce() {
        assertFalse(photoTagShouldConsumeMapClick(100L, 100L))
        assertTrue(photoTagShouldConsumeMapClick(101L, 100L))
    }

    @Test fun branchTabLabelOmitsRepeatedBusiness() {
        val poi = PhotoTagPoi(business = "Acme", location = "Main St 1")
        assertEquals("Main St 1", photoTagBranchTabLabel(poi, 0, "Acme"))
    }

    @Test fun placesSummaryReflectsFormNotDraftDuplicate() {
        val extra = photoTagPlacesExtraSummaryTags(
            formTags = mapOf("name" to "Cafe", "phone" to "+1"),
            draft = mapOf("name" to "Cafe", "opening_hours" to "24/7"),
        )
        assertEquals(mapOf("opening_hours" to "24/7"), extra)
    }

    @Test fun apiErrorUsesServerMessageNotInvalid() {
        val res = photoTagAnalyzeUserMessage(PhotoTagAnalyzeException(PhotoTagAnalyzeError.ApiError))
        assertEquals(Res.string.poi_photo_ai_analyze_error_server, res)
        val invalid = photoTagAnalyzeUserMessage(PhotoTagAnalyzeException(PhotoTagAnalyzeError.InvalidResponse))
        assertEquals(Res.string.poi_photo_ai_analyze_error_invalid, invalid)
    }

    @Test fun searchCenterStableAcrossMapPans() {
        val session = PhotoTagSession()
        val anchor = LatLon(47.7, 9.07)
        session.targetSearchAnchor[0] = anchor
        val center = photoTagResolveSearchCenter(session, 0, gps = null, liveMapCenter = LatLon(48.0, 10.0))
        assertEquals(anchor, center)
    }

    @Test fun branchSwitchClearsFocusLatchAndRequestsMapFocus() {
        val session = PhotoTagSession()
        session.poiIndex = 0
        session.focusedAnchors[1] = LatLon(1.0, 2.0)
        photoTagSelectBranch(session, 1, mapSurvey = true)
        assertFalse(session.focusedAnchors.containsKey(1))
        assertEquals(1, session.branchMapFocusEpoch[1])
    }

    @Test fun autoAdvanceActivatesNextBranchWithMapFocus() {
        val session = PhotoTagSession()
        session.response = PhotoTagResponse(pois = listOf(PhotoTagPoi(), PhotoTagPoi()))
        session.entries[0] = session.entry(0).copy(saved = true)
        val next = session.response!!.pois.indices.firstOrNull { !session.entry(it).saved }
        assertEquals(1, next)
        photoTagActivateBranchForTarget(session, next!!)
        assertEquals(1, session.poiIndex)
        assertEquals(1, session.branchMapFocusEpoch[1])
    }

    @Test fun resolveBranchMapFocusUsesExistingElementCenter() {
        val session = PhotoTagSession()
        session.entries[0] = PhotoTagEntryPersist(
            targetKeyType = ElementType.NODE.name,
            targetKeyId = 42L,
            targetResolved = true,
        )
        val elementPin = LatLon(47.0, 9.0)
        val focus = photoTagResolveBranchMapFocus(session, 0) { key ->
            if (key.type == ElementType.NODE && key.id == 42L) elementPin else null
        }
        assertEquals(elementPin, focus)
    }
}