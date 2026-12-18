package de.westnordost.streetcomplete.data.search

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class Wgs84CoordinateSearchTest {
    @Test fun `valid decimal degrees with optional spaces and signs`() {
        val expected = LatLon(48.913745, 8.2544452)
        assertEquals(Wgs84CoordinateParseResult.Valid(expected), parseWgs84DecimalDegreesPair("48.913745, 8.2544452"))
        assertEquals(Wgs84CoordinateParseResult.Valid(LatLon(-33.87, 151.21)), parseWgs84DecimalDegreesPair("-33.87,151.21"))
        assertEquals(Wgs84CoordinateParseResult.Valid(LatLon(0.5, -0.5)), parseWgs84DecimalDegreesPair("  +0.5 , -0.5  "))
        assertEquals(Wgs84CoordinateParseResult.Valid(LatLon(0.0, 0.0)), parseWgs84DecimalDegreesPair("0,0"))
    }

    @Test fun `invalid ranges and non-finite values`() {
        assertEquals(Wgs84CoordinateParseResult.Invalid, parseWgs84DecimalDegreesPair("91, 0"))
        assertEquals(Wgs84CoordinateParseResult.Invalid, parseWgs84DecimalDegreesPair("-90.1, 0"))
        assertEquals(Wgs84CoordinateParseResult.Invalid, parseWgs84DecimalDegreesPair("0, 180.1"))
        assertEquals(Wgs84CoordinateParseResult.Invalid, parseWgs84DecimalDegreesPair("0, -181"))
    }

    @Test fun `incomplete or plain text is not a coordinate query`() {
        assertIs<Wgs84CoordinateParseResult.NotACoordinateQuery>(parseWgs84DecimalDegreesPair("48.913745"))
        assertIs<Wgs84CoordinateParseResult.NotACoordinateQuery>(parseWgs84DecimalDegreesPair("48.913745,"))
        assertIs<Wgs84CoordinateParseResult.NotACoordinateQuery>(parseWgs84DecimalDegreesPair("Berlin"))
        assertIs<Wgs84CoordinateParseResult.NotACoordinateQuery>(parseWgs84DecimalDegreesPair("48.913745, 8.2544452 extra"))
        assertIs<Wgs84CoordinateParseResult.NotACoordinateQuery>(parseWgs84DecimalDegreesPair("Main Street, 1"))
    }
}