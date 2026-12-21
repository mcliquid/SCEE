package de.westnordost.streetcomplete.ui.poi_photo_ai

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.poi_photo_ai.PHOTO_TAG_GPS_MAX_AGE_MS
import kotlin.test.Test
import kotlin.test.assertEquals

class PhotoTagBranchNavTest {
    private val mapCenter = LatLon(48.0, 11.0)
    private val gps = LatLon(48.1, 11.1)

    @Test fun staleGpsFallsBackToMapCenterWithoutAddressHints() {
        val session = PhotoTagSession()
        val now = 1_000_000L
        val center = photoTagResolveSearchCenter(
            session = session,
            branchIndex = 0,
            gps = gps,
            liveMapCenter = mapCenter,
            gpsTimeMs = now - PHOTO_TAG_GPS_MAX_AGE_MS - 1,
            nowMs = now,
        )
        assertEquals(mapCenter, center)
    }

    @Test fun freshGpsUsedWithoutAddressHints() {
        val session = PhotoTagSession()
        val now = 2_000_000L
        val center = photoTagResolveSearchCenter(
            session = session,
            branchIndex = 0,
            gps = gps,
            liveMapCenter = mapCenter,
            gpsTimeMs = now - 1_000,
            nowMs = now,
        )
        assertEquals(gps, center)
    }
}