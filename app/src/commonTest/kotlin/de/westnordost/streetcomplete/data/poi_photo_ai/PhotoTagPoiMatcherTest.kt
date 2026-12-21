package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.data.osm.mapdata.ElementKey
import de.westnordost.streetcomplete.data.osm.mapdata.ElementType
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osm.mapdata.Node
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhotoTagPoiMatcherTest {
    private val center = LatLon(50.0, 8.0)

    @Test fun tier2NameContained() {
        val n = Node(1, center, mapOf(
            "shop" to "bakery", "name" to "Bäckerei Vogt",
            "addr:street" to "Haupt", "addr:housenumber" to "1",
        ))
        val hints = PhotoTagMatchHints(name = "Vogt", addrStreet = "Markt", addrHousenumber = "4")
        val match = matchPhotoTagPlaceCandidates(listOf(n to center), center, hints).single()
        assertEquals(PhotoTagCandidateTier.Similar, match.tier)
    }

    @Test
    fun ranksNameMatchHigher() {
        val node = Node(1, center, mapOf("shop" to "supermarket", "name" to "NORMA"))
        val hints = PhotoTagMatchHints(name = "NORMA", mainTagKey = "shop", mainTagValue = "supermarket")
        val matches = matchNearbyPhotoTagPois(
            listOf(node to center),
            gps = center,
            crosshair = center,
            hints = hints,
        )
        assertEquals(1, matches.size)
        assertEquals(ElementKey(ElementType.NODE, 1), matches.single().key)
    }

    @Test
    fun emptyWhenNoPlaceTags() {
        val node = Node(2, center, mapOf("highway" to "residential"))
        val matches = matchNearbyPhotoTagPois(
            listOf(node to center),
            gps = center,
            crosshair = center,
            hints = PhotoTagMatchHints(name = "Test"),
        )
        assertTrue(matches.isEmpty())
    }
}