package de.westnordost.streetcomplete.data.meta

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundaries
import kotlin.test.Test
import kotlin.test.assertEquals

class FeatureDictionaryCountryCodeTest {
    private val frankfurt = LatLon(50.1109, 8.6821)
    private val mainz = LatLon(50.0, 8.2711)

    @Test fun `uses first ISO subdivision when main boundaries only return country`() {
        val main = FakeBoundaries(mapOf(frankfurt to listOf("DE"), mainz to listOf("DE")))
        val nsi = FakeBoundaries(
            mapOf(
                frankfurt to listOf("STADTMOBIL-RHEIN-MAIN", "DE-HE"),
                mainz to listOf("STADTMOBIL-RHEIN-MAIN", "DE-RP"),
            ),
        )
        assertEquals("DE-HE", featureDictionaryCountryCode(frankfurt, main, nsi))
        assertEquals("DE-RP", featureDictionaryCountryCode(mainz, main, nsi))
    }

    @Test fun `keeps main subdivision when JOSM already has one`() {
        val london = LatLon(51.5072, -0.1276)
        val main = FakeBoundaries(mapOf(london to listOf("GB-ENG")))
        val nsi = FakeBoundaries(mapOf(london to listOf("GB-LON", "GB-ENG")))
        assertEquals("GB-ENG", featureDictionaryCountryCode(london, main, nsi))
    }

    @Test fun `falls back to main country when supplemental index is unavailable`() {
        val main = FakeBoundaries(mapOf(frankfurt to listOf("DE")))
        assertEquals("DE", featureDictionaryCountryCode(frankfurt, main, null))
    }

    private class FakeBoundaries(private val idsByPosition: Map<LatLon, List<String>>) : CountryBoundaries {
        override fun isInAny(position: LatLon, countries: de.westnordost.streetcomplete.util.countryboundaries.Countries) = false
        override fun getIds(position: LatLon) = idsByPosition[position].orEmpty()
        override fun intersects(
            bbox: de.westnordost.streetcomplete.data.osm.mapdata.BoundingBox,
            countries: de.westnordost.streetcomplete.util.countryboundaries.Countries,
        ) = false
        override fun getContainingIds(bbox: de.westnordost.streetcomplete.data.osm.mapdata.BoundingBox) = emptySet<String>()
    }
}