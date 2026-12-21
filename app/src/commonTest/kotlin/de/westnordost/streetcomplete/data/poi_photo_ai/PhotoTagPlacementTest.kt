package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osm.mapdata.Node
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagAnchor
import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagEntryPersist
import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagSession
import de.westnordost.streetcomplete.ui.poi_photo_ai.placementAnchor
import de.westnordost.streetcomplete.ui.poi_photo_ai.photoTagBranchMapFocus
import de.westnordost.streetcomplete.ui.poi_photo_ai.photoTagNewPinForEntry
import de.westnordost.streetcomplete.ui.poi_photo_ai.photoTagResolveSearchCenter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AP7d: geographic placement for multi-branch map survey (AP7c Meersburg→Markdorf). */
class PhotoTagPlacementTest {
    private val markdorfGps = LatLon(47.72075, 9.39045)
    private val meersburgAnchor = LatLon(47.69404, 9.27255)

    @Test fun ap7c_pinOnGpsWithRemoteAnchorBlockedOnSave() {
        assertFalse(photoTagNewPinSaveAllowed(markdorfGps, meersburgAnchor))
        assertTrue(photoTagNewPinSaveAllowed(meersburgAnchor, meersburgAnchor))
    }

    @Test fun newPoiPinNeverUsesGpsBias() {
        assertEquals(meersburgAnchor, photoTagNewPoiPinPosition(meersburgAnchor))
    }

    @Test fun autoTargetSkipsGeographicallyInconsistentExact() {
        val stackedWrong = Node(
            99, markdorfGps,
            mapOf(
                "shop" to "bakery",
                "name" to "Bäckerei Kornblume",
                "addr:street" to "Unterstadtstraße",
                "addr:housenumber" to "12",
                "addr:city" to "Meersburg",
            ),
        )
        val hints = photoTagMatchHintsFromTags(
            mapOf(
                "shop" to "bakery",
                "name" to "Bäckerei Kornblume",
                "addr:street" to "Unterstadtstraße",
                "addr:housenumber" to "12",
                "addr:city" to "Meersburg",
            ),
        )
        val candidates = matchPhotoTagPlaceCandidates(listOf(stackedWrong to markdorfGps), meersburgAnchor, hints)
        assertNull(pickAutomaticPhotoTagTarget(candidates, meersburgAnchor, hints))
    }

    @Test fun branchSearchCenterUsesResolvedAnchorNotGps() {
        val session = PhotoTagSession()
        session.targetSearchAnchor[1] = meersburgAnchor
        val center = photoTagResolveSearchCenter(
            session, 1, markdorfGps, markdorfGps,
            mapOf("addr:city" to "Meersburg", "addr:street" to "Unterstadtstraße"),
        )
        assertEquals(meersburgAnchor, center)
    }

    @Test fun branchMapFocusRestoresResolvedAnchor() {
        val result = PhotoTagTargetResolveResult(
            candidates = emptyList(),
            loadState = PhotoTagTargetLoadState.Ready,
            anchor = PhotoTagAnchor(meersburgAnchor, exact = true),
            autoTarget = null,
            newPoiPin = meersburgAnchor,
        )
        val focus = photoTagBranchMapFocus(result, PhotoTagEntryPersist())
        assertEquals(meersburgAnchor, focus)
    }

    @Test fun suggestedPinAllowedAtAddressAnchorWithRemoteGpsBias() {
        val overlingen = LatLon(47.7664360, 9.1610932)
        val anchor = PhotoTagAnchor(overlingen, exact = true)
        val result = PhotoTagTargetResolveResult(
            candidates = emptyList(),
            loadState = PhotoTagTargetLoadState.Ready,
            anchor = anchor,
            autoTarget = null,
            newPoiPin = overlingen,
        )
        val placementAnchor = photoTagPlacementAnchor(result)
        assertEquals(overlingen, placementAnchor)
        assertTrue(photoTagNewPinSaveAllowed(overlingen, placementAnchor))
    }

    @Test fun suggestedPinAllowedWhenAnchorRecordMissingButSearchAnchorSet() {
        val overlingen = LatLon(47.7664360, 9.1610932)
        val result = PhotoTagTargetResolveResult(
            candidates = emptyList(),
            loadState = PhotoTagTargetLoadState.Ready,
            anchor = null,
            autoTarget = null,
            newPoiPin = overlingen,
        )
        assertEquals(overlingen, photoTagPlacementAnchor(result))
        assertTrue(photoTagNewPinSaveAllowed(overlingen, overlingen))
    }

    @Test fun skipPlacementWhenExactAnchorAndUnoccupied() {
        val anchor = LatLon(47.7664360, 9.1610932)
        val result = PhotoTagTargetResolveResult(
            candidates = emptyList(),
            loadState = PhotoTagTargetLoadState.Ready,
            anchor = PhotoTagAnchor(anchor, exact = true),
            autoTarget = null,
            newPoiPin = anchor,
        )
        assertTrue(photoTagSkipNewPoiPlacement(result))
    }

    @Test fun keepPlacementWhenSameAddressCandidateExists() {
        val anchor = LatLon(47.7664360, 9.1610932)
        val candidate = PhotoTagPlaceCandidate(
            key = de.westnordost.streetcomplete.data.osm.mapdata.ElementKey(
                de.westnordost.streetcomplete.data.osm.mapdata.ElementType.NODE, 1,
            ),
            label = "Other",
            position = anchor,
            tier = PhotoTagCandidateTier.SameAddress,
            distanceToAnchorMeters = 5.0,
            tags = emptyMap(),
        )
        val result = PhotoTagTargetResolveResult(
            candidates = listOf(candidate),
            loadState = PhotoTagTargetLoadState.Ready,
            anchor = PhotoTagAnchor(anchor, exact = true),
            autoTarget = null,
            newPoiPin = anchor,
        )
        assertFalse(photoTagSkipNewPoiPlacement(result))
    }

    @Test fun placementSaveBiasPrefersStoredBranchAnchor() {
        val session = PhotoTagSession()
        session.targetSearchAnchor[0] = meersburgAnchor
        assertEquals(meersburgAnchor, session.placementAnchor(0))
        assertFalse(photoTagNewPinSaveAllowed(markdorfGps, session.placementAnchor(0)))
    }

    @Test fun createNodeUsesExplicitPinOnly() {
        val entry = PhotoTagEntryPersist(
            targetResolved = true,
            newPinLat = meersburgAnchor.latitude,
            newPinLon = meersburgAnchor.longitude,
        )
        assertEquals(meersburgAnchor, photoTagNewPinForEntry(entry))
        assertNull(photoTagNewPinForEntry(PhotoTagEntryPersist(targetResolved = false, newPinLat = 1.0, newPinLon = 2.0)))
    }
}