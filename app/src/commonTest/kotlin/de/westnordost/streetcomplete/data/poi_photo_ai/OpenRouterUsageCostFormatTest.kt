package de.westnordost.streetcomplete.data.poi_photo_ai

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OpenRouterUsageCostFormatTest {
    @Test fun showsUsdOnlyWithoutRate() {
        val line = assertNotNull(formatUsageCostLine(1.0, null))
        assertTrue(line.startsWith("$"))
        assertTrue('1' in line)
    }

    @Test fun showsApproxEurAndUsd() {
        val line = assertNotNull(formatUsageCostLine(10.0, 1.25))
        assertTrue(line.contains("≈"))
        assertTrue(line.contains("€"))
        assertTrue(line.contains("$"))
    }
}