package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import de.westnordost.streetcomplete.ui.util.photo.PhotoCropRect
import de.westnordost.streetcomplete.ui.util.photo.rotated
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhotoCropLayoutTest {
    @Test
    fun roundTripNormalizedCrop() {
        val crop = PhotoCropRect(0.1f, 0.2f, 0.8f, 0.9f)
        val view = bitmapCropToViewRect(1000, 800, 400f, 300f, crop)
        val back = viewRectToBitmapCrop(1000, 800, 400f, 300f, view, minEdgePx = 12f)
        assertEquals(crop.left, back.left, 0.02f)
        assertEquals(crop.top, back.top, 0.02f)
        assertEquals(crop.right, back.right, 0.02f)
        assertEquals(crop.bottom, back.bottom, 0.02f)
    }

    @Test
    fun letterboxedBoundsCenterImage() {
        val bounds = bitmapDisplayBounds(2000, 1000, 400f, 400f)
        assertEquals(0f, bounds.left, 0.1f)
        assertEquals(100f, bounds.top, 0.1f)
        assertEquals(400f, bounds.right, 0.1f)
        assertEquals(300f, bounds.bottom, 0.1f)
    }

    @Test
    fun smallCropMuchBelowFivePercent() {
        val bounds = bitmapDisplayBounds(4000, 3000, 400f, 300f)
        val tiny = Rect(bounds.left + 10f, bounds.top + 10f, bounds.left + 22f, bounds.top + 20f)
        val crop = viewRectToBitmapCrop(4000, 3000, 400f, 300f, tiny, minEdgePx = 12f)
        assertTrue(crop.right - crop.left < 0.05f)
        assertTrue(crop.bottom - crop.top < 0.05f)
        assertTrue(crop.right - crop.left > 0.001f)
    }

    @Test fun rotatedCropRoundTrip() {
        val start = PhotoCropRect(0.1f, 0.2f, 0.7f, 0.8f)
        var c = start
        repeat(4) { c = c.rotated(clockwise = true) }
        assertEquals(start.left, c.left, 0.001f)
        assertEquals(start.top, c.top, 0.001f)
        assertEquals(start.right, c.right, 0.001f)
        assertEquals(start.bottom, c.bottom, 0.001f)
    }

    @Test
    fun cornerResizeKeepsOppositeAnchor() {
        val start = Rect(50f, 50f, 150f, 150f)
        val resized = dragViewCrop(PhotoCropDragHandle.BottomRight, start, Offset(20f, 10f))
        assertEquals(50f, resized.left)
        assertEquals(50f, resized.top)
        assertEquals(170f, resized.right)
        assertEquals(160f, resized.bottom)
    }
}