package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osm.mapdata.ElementType
import de.westnordost.streetcomplete.data.osm.mapdata.Node
import de.westnordost.streetcomplete.testutils.rel
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.data.search.PhotonPlace
import de.westnordost.streetcomplete.data.search.PlaceType
import de.westnordost.streetcomplete.data.search.parsePhotonResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import de.westnordost.streetcomplete.util.math.distanceTo
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoTagTargetFinderTest {
    private val markdorf = LatLon(47.7, 9.07)
    private val uberlingen = LatLon(47.7, 9.16)

    @Test fun u40_noPhotonWithoutCity() {
        val hints = PhotoTagMatchHints(addrStreet = "Hauptstraße", addrHousenumber = "3")
        assertNull(photoTagPhotonQuery(hints))
    }

    @Test fun u31_autoTargetUniqueExact() {
        val n = Node(1, markdorf, mapOf("shop" to "bicycle", "name" to "Idealrad", "addr:street" to "Markt", "addr:housenumber" to "4"))
        val hints = photoTagMatchHintsFromTags(mapOf("name" to "Idealrad", "shop" to "bicycle", "addr:street" to "Markt", "addr:housenumber" to "4"))
        val candidates = matchPhotoTagPlaceCandidates(listOf(n to markdorf), markdorf, hints)
        assertEquals(1, candidates.size)
        assertEquals(PhotoTagCandidateTier.Exact, candidates.single().tier)
        assertEquals(n.key, pickAutomaticPhotoTagTarget(candidates)?.key)
    }

    @Test fun u32_notUniqueNoAuto() {
        val hints = photoTagMatchHintsFromTags(mapOf("name" to "Idealrad"))
        val a = Node(1, markdorf, mapOf("shop" to "bicycle", "name" to "Idealrad"))
        val b = Node(2, LatLon(markdorf.latitude + 0.0002, markdorf.longitude), mapOf("shop" to "bicycle", "name" to "Idealrad"))
        val candidates = matchPhotoTagPlaceCandidates(listOf(a to markdorf, b to LatLon(markdorf.latitude + 0.0002, markdorf.longitude)), markdorf, hints, gpsOnlyAnchor = true)
        assertTrue(candidates.count { it.tier == PhotoTagCandidateTier.Exact } >= 2)
        assertNull(pickAutomaticPhotoTagTarget(candidates))
    }

    @Test fun u36_vacantNeverAuto() {
        val vacant = Node(3, markdorf, mapOf("shop" to "vacant", "name" to "Leer", "addr:street" to "Haupt", "addr:housenumber" to "1"))
        val hints = photoTagMatchHintsFromTags(mapOf("addr:street" to "Haupt", "addr:housenumber" to "1"))
        val candidates = matchPhotoTagPlaceCandidates(listOf(vacant to markdorf), markdorf, hints)
        assertTrue(candidates.any { it.isVacant })
        assertNull(pickAutomaticPhotoTagTarget(candidates))
    }

    @Test fun search_bbox_uses_meters_not_kilometers() {
        val bbox = photoTagDownloadBbox(markdorf, radiusMeters = 100.0)
        val corner = LatLon(bbox.max.latitude, bbox.max.longitude)
        assertTrue(corner.distanceTo(markdorf) > 50.0)
        assertTrue(corner.distanceTo(markdorf) < 200.0)
    }

    @Test fun nearest_place_within_radius() {
        val center = markdorf
        val at15m = LatLon(center.latitude + 0.000135, center.longitude)
        val at120m = LatLon(center.latitude + 0.00108, center.longitude)
        val mid = Node(1, at15m, mapOf("shop" to "bicycle"))
        val far = Node(2, at120m, mapOf("shop" to "bicycle"))
        val elements = listOf(mid to at15m, far to at120m)
        assertTrue(at15m.distanceTo(center) in 10.0..50.0)
        assertTrue(at120m.distanceTo(center) in 100.0..150.0)
        assertNull(nearestPhotoTagPlaceAt(elements, center, 10.0))
        assertEquals(mid.key, nearestPhotoTagPlaceAt(elements, center, 50.0))
        assertEquals(mid.key, nearestPhotoTagPlaceAt(elements, center, 100.0))
        assertNull(nearestPhotoTagPlaceAt(listOf(far to at120m), center, 100.0))
    }

    @Test fun wayAndRelationPlaceCandidates() {
        val hints = photoTagMatchHintsFromTags(mapOf("name" to "Café", "shop" to "cafe"))
        val wayEl = way(10, tags = mapOf("shop" to "cafe", "name" to "Café"))
        val relEl = rel(20, tags = mapOf("shop" to "cafe", "name" to "Café"))
        val candidates = matchPhotoTagPlaceCandidates(
            listOf(wayEl to markdorf, relEl to markdorf),
            markdorf,
            hints,
        )
        assertEquals(2, candidates.size)
        assertTrue(candidates.any { it.key.type == ElementType.WAY })
        assertTrue(candidates.any { it.key.type == ElementType.RELATION })
    }

    @Test fun ap7d_newPinStaysAtAddressNotGpsBias() {
        val address = LatLon(47.694, 9.273)
        val gpsBias = markdorf
        val pin = photoTagNewPoiPinPosition(address)
        assertEquals(address, pin)
        assertFalse(pin.distanceTo(gpsBias) < 1000.0)
    }

    @Test fun u39_wrongTownRejected() {
        val hints = PhotoTagMatchHints(addrCity = "Überlingen", addrStreet = "Münsterstraße", addrHousenumber = "1")
        val place = PhotonPlace("Münsterstraße 1", "Markdorf", markdorf, PlaceType.Address)
        assertFalse(photoTagAcceptPhotonPlace(place, hints))
    }

    @Test fun onlyMatchingPhotonHouseCanSkipPlacement() {
        val hints = PhotoTagMatchHints(addrStreet = "Markt", addrHousenumber = "4", addrCity = "Markdorf")
        val response = """{"type":"FeatureCollection","features":[{"type":"Feature",
            "geometry":{"type":"Point","coordinates":[9.07,47.7]},
            "properties":{"type":"house","street":"Markt","housenumber":"4","city":"Markdorf"}}]}"""
        val house = parsePhotonResponse(response).single()
        fun result(place: PhotonPlace): PhotoTagTargetResolveResult {
            val anchor = assertNotNull(photoTagAnchorFromPhoton(place, hints))
            return PhotoTagTargetResolveResult(emptyList(), PhotoTagTargetLoadState.Ready, anchor, null, anchor.position)
        }
        assertEquals(markdorf, result(house).newPoiPin)
        assertTrue(photoTagSkipNewPoiPlacement(result(house)))
        for (inexact in listOf(house.copy(type = PlaceType.Street), house.copy(type = PlaceType.City),
            house.copy(houseNumber = null), house.copy(houseNumber = "5"), house.copy(street = "Other"))) {
            val match = result(inexact)
            assertFalse(photoTagSkipNewPoiPlacement(match))
            assertTrue(photoTagMayStartNewPoiPlacement(match.loadState, match.anchor))
        }
    }

    @Test fun houseRangesDoNotExpand() {
        assertTrue(photoTagHousenumberEqual("1-2147483647", "2147483646"))
        assertTrue(photoTagHousenumberEqual("2;4-8", "7-12"))
        assertFalse(photoTagHousenumberEqual("9-2", "2"))
        assertFalse(photoTagHousenumberEqual("1-999999999999", "1"))
        assertFalse(photoTagHousenumberEqual("4-", "4"))
        assertFalse(photoTagHousenumberEqual("4a", "4"))
    }
}
