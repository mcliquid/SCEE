package de.westnordost.streetcomplete.screens.main.map

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MapScaleTest {
    @Test fun `validMapMetersPerDp rejects unavailable values`() {
        assertNull(validMapMetersPerDp(null))
        assertNull(validMapMetersPerDp(0.0))
        assertNull(validMapMetersPerDp(-1.0))
        assertNull(validMapMetersPerDp(Double.NaN))
        assertNull(validMapMetersPerDp(Double.POSITIVE_INFINITY))
    }

    @Test fun `validMapMetersPerDp accepts positive finite scale`() {
        assertEquals(0.5, validMapMetersPerDp(0.5))
    }

}