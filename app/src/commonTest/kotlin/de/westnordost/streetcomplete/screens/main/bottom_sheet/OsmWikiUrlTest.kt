package de.westnordost.streetcomplete.screens.main.bottom_sheet

import kotlin.test.Test
import kotlin.test.assertEquals

class OsmWikiUrlTest {
    private val wiki = "https://wiki.openstreetmap.org/wiki/"

    @Test fun `known value opens tag page`() {
        assertEquals("${wiki}Tag:highway%3Dresidential", osmWikiUrl("highway", "residential", listOf("residential")))
    }

    @Test fun `free value opens key page`() {
        assertEquals("${wiki}Key:name", osmWikiUrl("name", "Café & Bar #1", null))
        assertEquals("${wiki}Key:highway", osmWikiUrl("highway", "foo", listOf("residential")))
    }

    @Test fun `empty value opens key page`() {
        assertEquals("${wiki}Key:highway", osmWikiUrl("highway", "", listOf("residential")))
    }

    @Test fun `colon in key is encoded`() {
        assertEquals("${wiki}Key:addr%3Ahousenumber", osmWikiUrl("addr:housenumber", "12", null))
        assertEquals("${wiki}Tag:parking%3Aboth%3Dlane", osmWikiUrl("parking:both", "lane", listOf("lane")))
    }

    @Test fun `special characters in value are encoded and spaces become underscores`() {
        assertEquals(
            "${wiki}Tag:cuisine%3Dfish_%26_chips%3F%2B",
            osmWikiUrl("cuisine", "fish & chips?+", listOf("fish & chips?+"))
        )
    }

    @Test fun `surrounding whitespace is ignored`() {
        assertEquals("${wiki}Tag:highway%3Dresidential", osmWikiUrl(" highway ", " residential ", listOf("residential")))
    }
}
