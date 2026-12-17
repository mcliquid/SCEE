package de.westnordost.streetcomplete.osm.traffic_sign

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TrafficSignToolLinkTest {

    @Test fun `the whole combination is passed`() {
        assertEquals(
            "https://trafficsigns.osm-verkehrswende.org/DE?signs=DE%3A260%2C1026-36%2C1022-11",
            trafficSignToolUrl(parseDE("DE:260,1026-36,1022-11"))
        )
    }

    @Test fun `values and several groups are encoded`() {
        assertEquals(
            "https://trafficsigns.osm-verkehrswende.org/DE?signs=DE%3A274-50%3B240",
            // as the catalogue writes it
            trafficSignToolUrl(parseDE("DE:274[50];240"))
        )
    }

    @Test fun `links preserve variable values free text and directions`() {
        val signs = TrafficSignWaySigns(parseDE("DE:274[47],1040-30[16-18];240"),
            parseDE("DE:260,\"Kleinkrafträder frei + & # ? %\""))
        for (v in listOfNotNull(signs.forward, signs.backward, parseDE("DE:99999"))) {
            val url = requireNotNull(trafficSignToolUrl(v))
            val decoded = java.net.URLDecoder.decode(url.substringAfter("?signs="), "UTF-8")
            assertEquals(v.toOsmValue(), decoded)
            assertEquals(v, parseDE(decoded))
        }
        assertEquals("DE:274[47],1040-30[16-18];240", signs.forward?.toOsmValue())
        assertEquals("DE:260,\"Kleinkrafträder frei + & # ? %\"", signs.backward?.toOsmValue())
    }

    @Test fun `no link without signs`() {
        for (v in listOf("", "none", "city_limit", "GB:260", "DE:274[")) assertNull(trafficSignToolUrl(parseDE(v)), v)
        assertNull(trafficSignToolUrl(TrafficSignValue.NONE))
        assertNull(trafficSignToolUrl(parseDE("yes")))
    }
}
