package de.westnordost.streetcomplete.screens.main.map

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.screens.main.ShownBottomSheet
import org.maplibre.compose.util.DpPadding
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class PlacementProjectionTest {
    private val mapW = 400.dp
    private val mapH = 800.dp
    private val openFormPadding = DpPadding(left = 0.dp, top = 56.dp, right = 0.dp, bottom = 280.dp)

    @Test fun `different anchor padding yields different projected coordinates`() {
        val paddedOffset = crosshairScreenOffset(mapW, mapH, openFormPadding)
        val centerOffset = crosshairScreenOffset(mapW, mapH, DpPadding.Zero)
        val padded = projectForTest(paddedOffset)
        val center = projectForTest(centerOffset)
        assertNotEquals(padded, center)
    }

    @Test fun `sheet types use the offset expected from their placement anchor kind`() {
        val notePadding = ShownBottomSheet.CreateOsmNote(null)
            .placementAnchorKind()
            .anchorPadding(openFormPadding)
        val insertPadding = ShownBottomSheet.InsertNode(LatLon(0.0, 0.0))
            .placementAnchorKind()
            .anchorPadding(openFormPadding)
        assertEquals(
            crosshairScreenOffset(mapW, mapH, notePadding),
            crosshairScreenOffset(mapW, mapH, openFormPadding),
        )
        assertEquals(
            crosshairScreenOffset(mapW, mapH, insertPadding),
            crosshairScreenOffset(mapW, mapH, DpPadding.Zero),
        )
    }

    @Test fun `landscape open-form anchor shifts horizontally`() {
        val landscape = DpPadding(left = 320.dp, top = 56.dp, right = 16.dp, bottom = 56.dp)
        val offset = crosshairScreenOffset(900.dp, 500.dp, landscape)
        val center = crosshairScreenOffset(900.dp, 500.dp, DpPadding.Zero)
        assertNotEquals(offset.x, center.x)
        assertNotEquals(projectForTest(offset), projectForTest(center))
    }

    @Test fun `rotation changes viewport size and open-form padding move the projected anchor`() {
        val portraitPadding = DpPadding(left = 0.dp, top = 56.dp, right = 0.dp, bottom = 280.dp)
        val landscapePadding = DpPadding(left = 360.dp, top = 56.dp, right = 16.dp, bottom = 56.dp)
        val portrait = crosshairScreenOffset(400.dp, 800.dp, portraitPadding)
        val landscape = crosshairScreenOffset(800.dp, 400.dp, landscapePadding)
        assertNotEquals(portrait, landscape)
        assertNotEquals(projectForTest(portrait), projectForTest(landscape))
    }

    /** Stand-in for [Viewport.positionFromScreenLocation]: 0.001° per dp from map origin. */
    private fun projectForTest(screenOffset: androidx.compose.ui.unit.DpOffset): LatLon =
        LatLon(screenOffset.y.value * 0.001, screenOffset.x.value * 0.001)
}