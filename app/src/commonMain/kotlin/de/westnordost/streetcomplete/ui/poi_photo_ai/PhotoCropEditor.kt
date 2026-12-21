package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.ui.util.photo.PhotoCropRect
import de.westnordost.streetcomplete.ui.util.photo.PoiPhotoDisplayImage

@Composable
fun PhotoCropEditor(
    image: PoiPhotoDisplayImage,
    crop: PhotoCropRect,
    onCropChange: (PhotoCropRect) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val currentCrop by rememberUpdatedState(crop)
    val updateCrop by rememberUpdatedState(onCropChange)
    val density = LocalDensity.current
    val handleRadiusPx = with(density) { 24.dp.toPx() }
    val minEdgePx = with(density) { 40.dp.toPx() }
    BoxWithConstraints(modifier) {
        val containerW = constraints.maxWidth.toFloat()
        val containerH = constraints.maxHeight.toFloat()
        val viewCrop = bitmapCropToViewRect(image.width, image.height, containerW, containerH, crop)
        Box {
            PoiPhotoDisplayBitmap(image, Modifier.fillMaxSize())
            Canvas(
                Modifier.fillMaxSize().pointerInput(image, containerW, containerH, enabled) {
                    if (!enabled) return@pointerInput
                    val bounds = bitmapDisplayBounds(image.width, image.height, containerW, containerH)
                    var start = Rect.Zero
                    var handle = PhotoCropDragHandle.Move
                    var origin = Offset.Zero
                    var dragging = false
                    detectDragGestures(
                        orientationLock = null,
                        onDragStart = { down, _, _ ->
                            start = bitmapCropToViewRect(
                                image.width, image.height, containerW, containerH, currentCrop,
                            )
                            origin = down.position
                            when (val hit = photoCropHitHandle(start, origin, handleRadiusPx)) {
                                is PhotoCropHit.Outside -> dragging = false
                                is PhotoCropHit.Handle -> {
                                    handle = hit.handle
                                    dragging = true
                                }
                            }
                        },
                        onDrag = { change, _ ->
                            if (!dragging) return@detectDragGestures
                            change.consume()
                            val totalDrag = change.position - origin
                            // Moving against an edge must not resize the selection.
                            val delta = if (handle == PhotoCropDragHandle.Move) Offset(
                                totalDrag.x.coerceIn((bounds.left - start.left).coerceAtMost(0f), (bounds.right - start.right).coerceAtLeast(0f)),
                                totalDrag.y.coerceIn((bounds.top - start.top).coerceAtMost(0f), (bounds.bottom - start.bottom).coerceAtLeast(0f)),
                            ) else totalDrag
                            val dragged = dragViewCrop(handle, start, delta)
                            updateCrop(
                                viewRectToBitmapCrop(
                                    image.width, image.height, containerW, containerH, dragged, minEdgePx,
                                ),
                            )
                        },
                    )
                },
            ) {
                val outer = Path().apply {
                    addRect(Rect(0f, 0f, size.width, size.height))
                    addRect(viewCrop)
                    fillType = PathFillType.EvenOdd
                }
                drawPath(outer, Color.Black.copy(alpha = 0.55f))
                drawRect(
                    Color.White,
                    topLeft = Offset(viewCrop.left, viewCrop.top),
                    size = viewCrop.size,
                    style = Stroke(width = 2f),
                )
                val bracket = with(density) { 24.dp.toPx() }
                val thick = with(density) { 4.dp.toPx() }
                val outline = Stroke(width = thick + 2f)
                val corners = listOf(
                    Offset(viewCrop.left, viewCrop.top),
                    Offset(viewCrop.right, viewCrop.top),
                    Offset(viewCrop.left, viewCrop.bottom),
                    Offset(viewCrop.right, viewCrop.bottom),
                )
                for (corner in corners) {
                    val horiz = if (corner.x == viewCrop.left) 1 else -1
                    val vert = if (corner.y == viewCrop.top) 1 else -1
                    val path = Path().apply {
                        moveTo(corner.x, corner.y + vert * bracket)
                        lineTo(corner.x, corner.y)
                        lineTo(corner.x + horiz * bracket, corner.y)
                    }
                    drawPath(path, Color.Black.copy(alpha = 0.85f), style = outline)
                    drawPath(path, Color.White, style = Stroke(width = thick))
                }
            }
        }
    }
}
