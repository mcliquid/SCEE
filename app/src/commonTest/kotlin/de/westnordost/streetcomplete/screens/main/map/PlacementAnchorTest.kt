package de.westnordost.streetcomplete.screens.main.map

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.screens.main.ShownBottomSheet
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.testutils.feature
import org.maplibre.compose.util.DpPadding
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlacementAnchorTest {
    private val openFormPadding = DpPadding(left = 0.dp, top = 56.dp, right = 0.dp, bottom = 280.dp)

    @Test fun `create note and add POI use padded map center`() {
        assertEquals(
            PlacementAnchorKind.OpenFormPaddedMapCenter,
            ShownBottomSheet.CreateOsmNote(null).placementAnchorKind(),
        )
        assertEquals(
            PlacementAnchorKind.OpenFormPaddedMapCenter,
            ShownBottomSheet.AddPoi(LatLon(0.0, 0.0), feature(id = "bench")).placementAnchorKind(),
        )
        assertEquals(openFormPadding, PlacementAnchorKind.OpenFormPaddedMapCenter.anchorPadding(openFormPadding))
    }

    @Test fun `insert node overlay and quests use full viewport center`() {
        assertEquals(
            PlacementAnchorKind.MapViewportCenter,
            ShownBottomSheet.InsertNode(LatLon(1.0, 2.0)).placementAnchorKind(),
        )
        assertEquals(DpPadding.Zero, PlacementAnchorKind.MapViewportCenter.anchorPadding(openFormPadding))
    }

    @Test fun `HUD crosshair hidden while context POI or bottom sheet form is open`() {
        assertFalse(
            shouldShowHudPlacementCrosshair(
                isCreateNodeEnabled = true,
                isAddPoiOpen = true,
                isBottomSheetFormOpen = false,
            )
        )
        assertFalse(
            shouldShowHudPlacementCrosshair(
                isCreateNodeEnabled = true,
                isAddPoiOpen = false,
                isBottomSheetFormOpen = true,
            )
        )
        assertTrue(
            shouldShowHudPlacementCrosshair(
                isCreateNodeEnabled = true,
                isAddPoiOpen = false,
                isBottomSheetFormOpen = false,
            )
        )
    }

    @Test fun `camera sheet stays open for context POI without bottom sheet selection`() {
        assertFalse(shouldCloseCameraSheetOnNullBottomSheetSelection(isAddPoiOpen = true))
        assertTrue(shouldCloseCameraSheetOnNullBottomSheetSelection(isAddPoiOpen = false))
    }

    @Test fun `context POI refocuses camera when open form padding changes`() {
        val portrait = DpPadding(left = 0.dp, top = 56.dp, right = 0.dp, bottom = 280.dp)
        val landscape = DpPadding(left = 400.dp, top = 56.dp, right = 16.dp, bottom = 56.dp)
        assertTrue(shouldRefocusAddPoiCamera(portrait, landscape))
        assertFalse(shouldRefocusAddPoiCamera(portrait, portrait))
    }

}