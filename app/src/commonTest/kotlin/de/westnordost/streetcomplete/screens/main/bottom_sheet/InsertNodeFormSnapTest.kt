package de.westnordost.streetcomplete.screens.main.bottom_sheet

import de.westnordost.streetcomplete.data.osm.edits.create.CreateNodeAction
import de.westnordost.streetcomplete.data.osm.edits.create.createInsertNodeAction
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.util.math.PositionOnWaySegment
import de.westnordost.streetcomplete.util.math.getInsertNodeTargets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Regression: InsertNodeForm resolves targets from the crosshair ([mapPosition]), not the long-press point.
 *  Radii match 24 dp / 12 dp at [metersPerDp] (geographic meters = metersPerDp × dp). */
internal class InsertNodeFormSnapTest {
    private val footway = way(1, listOf(1, 2), mapOf("highway" to "footway"))
    private val cycleway = way(2, listOf(3, 4), mapOf("highway" to "cycleway"))
    private val ways = listOf(
        footway to listOf(LatLon(0.0, -0.001), LatLon(0.0, 0.001)),
        cycleway to listOf(LatLon(0.00002, -0.001), LatLon(0.00002, 0.001)),
    )

    private fun targetsAt(mapPosition: LatLon, metersPerDp: Double = 0.1) =
        mapPosition.getInsertNodeTargets(
            ways = ways,
            maxDistance = metersPerDp * 24,
            snapToVertexDistance = metersPerDp * 12,
            ambiguityDistance = metersPerDp * 12 / 4,
            allowPreselection = true,
        )

    @Test fun `ambiguous crosshair has no preselected target`() {
        assertNull(targetsAt(LatLon(0.00001, 0.0)).preselected)
    }

    @Test fun `moving crosshair onto footway selects footway only`() {
        val preselected = assertIs<PositionOnWaySegment>(targetsAt(LatLon(0.0, 0.0)).preselected)
        assertEquals(1L, preselected.wayId)
    }

    @Test fun `crosshair away from ways has no confirmable target`() {
        assertNull(targetsAt(LatLon(0.01, 0.0)).preselected)
    }

    @Test fun `zero map scale does not preselect away from ways`() {
        assertNull(targetsAt(LatLon(0.00001, 0.0), metersPerDp = 0.0).preselected)
    }

    @Test fun `saved action follows crosshair target not ambiguous long press`() {
        assertNull(targetsAt(LatLon(0.00001, 0.0)).preselected)
        val onFootway = assertIs<PositionOnWaySegment>(targetsAt(LatLon(0.0, 0.0)).preselected)
        val action = assertIs<CreateNodeAction>(createInsertNodeAction(onFootway, null, mapOf("barrier" to "bollard")) { emptyList() })
        assertEquals(1L, action.insertIntoWays.single().wayId)
    }
}