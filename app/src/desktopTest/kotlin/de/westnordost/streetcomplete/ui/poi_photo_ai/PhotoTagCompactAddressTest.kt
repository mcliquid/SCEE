package de.westnordost.streetcomplete.ui.poi_photo_ai

import kotlin.test.Test
import kotlin.test.assertEquals

class PhotoTagCompactAddressTest {
    @Test fun joinsStreetAndCity() {
        val addr = photoTagCompactAddress(
            mapOf(
                "addr:street" to "Hauptstraße",
                "addr:housenumber" to "12",
                "addr:postcode" to "88045",
                "addr:city" to "Friedrichshafen",
            ),
        )
        assertEquals("Hauptstraße 12, 88045 Friedrichshafen", addr)
    }
}