package de.westnordost.streetcomplete.screens.main.map

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.screens.main.ShownBottomSheet
import de.westnordost.streetcomplete.util.ktx.toLatLon
import org.maplibre.compose.camera.Viewport
import org.maplibre.compose.util.DpPadding

/** Which screen location corresponds to the visible placement marker for a map action. */
enum class PlacementAnchorKind {
    /** Center of the map area inside open-quest form padding (note and POI pins). */
    OpenFormPaddedMapCenter,
    /** Center of the full map viewport (Things HUD crosshair, overlay create, insert node, split way). */
    MapViewportCenter,
}

fun ShownBottomSheet.placementAnchorKind(): PlacementAnchorKind = when (this) {
    is ShownBottomSheet.CreateOsmNote -> PlacementAnchorKind.OpenFormPaddedMapCenter
    is ShownBottomSheet.AddPoi -> PlacementAnchorKind.OpenFormPaddedMapCenter
    is ShownBottomSheet.InsertNode -> PlacementAnchorKind.MapViewportCenter
    is ShownBottomSheet.Overlay -> PlacementAnchorKind.MapViewportCenter
    is ShownBottomSheet.OsmQuest -> PlacementAnchorKind.MapViewportCenter
    is ShownBottomSheet.OsmNoteQuest -> PlacementAnchorKind.MapViewportCenter
    is ShownBottomSheet.ExternalSourceQuest -> PlacementAnchorKind.MapViewportCenter
    ShownBottomSheet.PhotoTags -> PlacementAnchorKind.MapViewportCenter
}

fun PlacementAnchorKind.anchorPadding(openFormSheetPadding: DpPadding): DpPadding = when (this) {
    PlacementAnchorKind.OpenFormPaddedMapCenter -> openFormSheetPadding
    PlacementAnchorKind.MapViewportCenter -> DpPadding.Zero
}

/** Geographic position at [anchorPadding] on [viewport], or null while the viewport is unavailable. */
fun Viewport.placementLatLonAt(anchorPadding: DpPadding): LatLon? =
    positionAtCenter(anchorPadding)?.toLatLon()

/** Whether the Things-overlay HUD crosshair should stay visible (no second placement marker). */
fun shouldShowHudPlacementCrosshair(
    isCreateNodeEnabled: Boolean,
    isAddPoiOpen: Boolean,
    isBottomSheetFormOpen: Boolean,
): Boolean = isCreateNodeEnabled && !isAddPoiOpen && !isBottomSheetFormOpen

/** [CameraInspectionEffect] must not tear down the placement sheet while context-menu POI is open. */
fun shouldCloseCameraSheetOnNullBottomSheetSelection(isAddPoiOpen: Boolean): Boolean = !isAddPoiOpen

/** Context-menu POI must refocus the camera when form padding changes (rotation, window size). */
fun shouldRefocusAddPoiCamera(prevPadding: DpPadding, newPadding: DpPadding): Boolean =
    prevPadding != newPadding