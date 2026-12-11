package de.westnordost.streetcomplete.screens.main.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.compose.util.DpPadding
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.test.assertTrue

/** Compose layout checks for open-form placement (padding, then center). Uses a point marker,
 *  not [de.westnordost.streetcomplete.ui.common.Pin] bitmap geometry or a MapLibre viewport. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class OpenFormPlacementLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `open form placement chain matches padded projection in portrait`() {
        composePlacement(
            viewportWidth = 400.dp,
            viewportHeight = 800.dp,
            formPadding = PaddingValues.Absolute(left = 0.dp, top = 56.dp, right = 0.dp, bottom = 280.dp),
            anchorPadding = DpPadding(left = 0.dp, top = 56.dp, right = 0.dp, bottom = 280.dp),
        )
    }

    @Test fun `open form placement chain matches padded projection with asymmetric horizontal inset`() {
        compose.setContent {
            MaterialTheme {
                BoxWithConstraints(Modifier.fillMaxSize().testTag(MAP_VIEWPORT_TAG)) {
                    val sideSheet = maxWidth * 0.45f
                    val formPadding = PaddingValues.Absolute(
                        left = sideSheet,
                        top = 56.dp,
                        right = 16.dp,
                        bottom = 56.dp,
                    )
                    Box(
                        Modifier
                            .padding(formPadding)
                            .align(Alignment.Center)
                            .size(2.dp)
                            .testTag(PLACEMENT_ANCHOR_TAG),
                    )
                }
            }
        }
        val map = compose.onNodeWithTag(MAP_VIEWPORT_TAG).getUnclippedBoundsInRoot()
        val marker = compose.onNodeWithTag(PLACEMENT_ANCHOR_TAG).getUnclippedBoundsInRoot()
        val mapWidth = map.right - map.left
        val mapHeight = map.bottom - map.top
        val sideSheet = mapWidth * 0.45f
        val anchorPadding = DpPadding(left = sideSheet, top = 56.dp, right = 16.dp, bottom = 56.dp)
        val projected = crosshairScreenOffset(mapWidth, mapHeight, anchorPadding)
        assertAnchorAt(map, marker, projected)
    }

    @Test fun `open form placement chain matches padded projection in landscape`() {
        composePlacement(
            viewportWidth = 900.dp,
            viewportHeight = 500.dp,
            formPadding = PaddingValues.Absolute(left = 280.dp, top = 56.dp, right = 16.dp, bottom = 56.dp),
            anchorPadding = DpPadding(left = 280.dp, top = 56.dp, right = 16.dp, bottom = 56.dp),
        )
    }

    @Test fun `HUD crosshair chain matches full viewport center`() {
        composePlacement(
            viewportWidth = 400.dp,
            viewportHeight = 800.dp,
            formPadding = PaddingValues(),
            anchorPadding = DpPadding.Zero,
            hudCrosshair = true,
        )
    }

    private fun composePlacement(
        viewportWidth: androidx.compose.ui.unit.Dp,
        viewportHeight: androidx.compose.ui.unit.Dp,
        formPadding: PaddingValues,
        anchorPadding: DpPadding,
        hudCrosshair: Boolean = false,
    ) {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(viewportWidth, viewportHeight).testTag(MAP_VIEWPORT_TAG)) {
                    if (hudCrosshair) {
                        Box(Modifier.fillMaxSize()) {
                            Box(
                                Modifier
                                    .align(Alignment.Center)
                                    .size(2.dp)
                                    .testTag(PLACEMENT_ANCHOR_TAG),
                            )
                        }
                    } else {
                        Box(
                            Modifier
                                .padding(formPadding)
                                .align(Alignment.Center)
                                .size(2.dp)
                                .testTag(PLACEMENT_ANCHOR_TAG),
                        )
                    }
                }
            }
        }
        val map = compose.onNodeWithTag(MAP_VIEWPORT_TAG).getUnclippedBoundsInRoot()
        val marker = compose.onNodeWithTag(PLACEMENT_ANCHOR_TAG).getUnclippedBoundsInRoot()
        val mapWidth = map.right - map.left
        val mapHeight = map.bottom - map.top
        val projected = crosshairScreenOffset(mapWidth, mapHeight, anchorPadding)
        assertAnchorAt(map, marker, projected)
    }

    private fun assertAnchorAt(map: DpRect, marker: DpRect, projected: androidx.compose.ui.unit.DpOffset) {
        val markerCenterX = marker.left + (marker.right - marker.left) / 2
        val markerCenterY = marker.top + (marker.bottom - marker.top) / 2
        val expectedX = map.left + projected.x
        val expectedY = map.top + projected.y
        assertTrue(
            abs(markerCenterX.value - expectedX.value) < 2f,
            "horizontal mismatch: marker=$markerCenterX expected=$expectedX map=$map projected=$projected",
        )
        assertTrue(
            abs(markerCenterY.value - expectedY.value) < 2f,
            "vertical mismatch: marker=$markerCenterY expected=$expectedY map=$map projected=$projected",
        )
    }

    companion object {
        private const val MAP_VIEWPORT_TAG = "map_viewport"
        private const val PLACEMENT_ANCHOR_TAG = "placement_anchor"
    }
}