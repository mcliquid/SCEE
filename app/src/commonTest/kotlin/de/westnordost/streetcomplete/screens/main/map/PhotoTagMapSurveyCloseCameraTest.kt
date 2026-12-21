package de.westnordost.streetcomplete.screens.main.map

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertEquals
import androidx.compose.runtime.mutableStateOf
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagHost
import de.westnordost.streetcomplete.util.ktx.toPosition
import kotlinx.coroutines.test.runTest
import org.maplibre.compose.camera.CameraUpdate
import org.maplibre.compose.util.DpPadding
import kotlin.test.assertTrue
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.spatialk.geojson.Position

/** GH-78 AP8: photo-tag map save must not trigger [CameraInspectionEffect] sheet camera rewind. */
class PhotoTagMapSurveyCloseCameraTest {
    private val start = CameraPosition(center = Position(9.0, 47.0), zoom = 14.0, bearing = 0.0, pitch = 0.0)
    private val gps = LatLon(47.7, 9.1)
    private val saved = LatLon(47.76, 9.16)
    private val updates = mutableListOf<CameraUpdate>()
    private fun camera(following: Boolean) = MainMapCameraState(
        mutableStateOf(CameraMode.Browsing), mutableStateOf(following), mutableStateOf(false), mutableStateOf(true),
        currentPosition = { start }, animate = { update, _ -> updates += update },
        animateTo = { _, _ -> error("unexpected geometry") }, setPosition = { error("unexpected move") },
    ).also { it.openSheet() }

    @Test fun sheetCloseRestoresWhenPreviousRemembered() = runTest {
        val camera = camera(false)
        camera.focus(saved, DpPadding.Zero)
        camera.closeSheet(gps, null)
        assertEquals(listOf(saved.toPosition(), start.center), updates.map { it.center })
        assertFalse(camera.isSheetOpen)
    }

    @Test fun savedPhotoKeepsFocusEvenWhenFollowingGps() = runTest {
        for (following in listOf(false, true)) {
            updates.clear()
            val camera = camera(following)
            val host = PhotoTagHost.MapSurvey(
                gps = { gps }, mapCenter = { gps }, onFocusMap = {},
                onFocusMapAwait = { camera.focus(it, DpPadding.Zero) },
                onRetainMapPositionOnClose = camera::retainSavedPhotoPosition,
                onSubmitExisting = { _, _, _ -> }, onSubmitNew = { _, _ -> },
            )
            var dismissed = false
            host.closeAfterSave(saved) { dismissed = true }
            assertTrue(dismissed)
            camera.closeSheet(gps, null)
            camera.animateToPositionIfFollowing(gps, null)
            assertFalse(camera.isSheetOpen)
            assertEquals(saved.toPosition(), updates.single().center)
            assertEquals(DpPadding.Zero, updates.single().padding)
        }
    }

    @Test fun gpsFollowStillRecentersOnCloseEvenWithoutPrevious() = runTest {
        val camera = camera(true)
        camera.closeSheet(gps, null)
        assertEquals(gps.toPosition(), updates.single().center)
        assertTrue(camera.isFollowingPosition)
    }
}
