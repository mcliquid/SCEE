package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.ui.geometry.Rect
import de.westnordost.streetcomplete.ui.util.photo.PhotoCropRect

/** Letterboxed display rect of the bitmap inside the container (ContentScale.Fit). */
fun bitmapDisplayBounds(imageW: Int, imageH: Int, containerW: Float, containerH: Float): Rect {
    val scale = minOf(containerW / imageW, containerH / imageH)
    val displayW = imageW * scale
    val displayH = imageH * scale
    val offsetX = (containerW - displayW) / 2f
    val offsetY = (containerH - displayH) / 2f
    return Rect(offsetX, offsetY, offsetX + displayW, offsetY + displayH)
}

fun bitmapCropToViewRect(
    imageW: Int,
    imageH: Int,
    containerW: Float,
    containerH: Float,
    crop: PhotoCropRect,
): Rect {
    val bounds = bitmapDisplayBounds(imageW, imageH, containerW, containerH)
    val left = bounds.left + crop.left * bounds.width
    val top = bounds.top + crop.top * bounds.height
    val right = bounds.left + crop.right * bounds.width
    val bottom = bounds.top + crop.bottom * bounds.height
    return Rect(left, top, right, bottom)
}

fun clampViewCropToImage(
    view: Rect,
    imageBounds: Rect,
    minEdgePx: Float,
): Rect {
    val minW = minEdgePx.coerceAtMost(imageBounds.width)
    val minH = minEdgePx.coerceAtMost(imageBounds.height)
    var left = view.left.coerceIn(imageBounds.left, imageBounds.right - minW)
    var top = view.top.coerceIn(imageBounds.top, imageBounds.bottom - minH)
    var right = view.right.coerceIn(left + minW, imageBounds.right)
    var bottom = view.bottom.coerceIn(top + minH, imageBounds.bottom)
    if (right - left < minW) {
        if (left > imageBounds.left) left = right - minW else right = left + minW
    }
    if (bottom - top < minH) {
        if (top > imageBounds.top) top = bottom - minH else bottom = top + minH
    }
    left = left.coerceIn(imageBounds.left, imageBounds.right - minW)
    top = top.coerceIn(imageBounds.top, imageBounds.bottom - minH)
    right = right.coerceIn(left + minW, imageBounds.right)
    bottom = bottom.coerceIn(top + minH, imageBounds.bottom)
    return Rect(left, top, right, bottom)
}

fun viewRectToBitmapCrop(
    imageW: Int,
    imageH: Int,
    containerW: Float,
    containerH: Float,
    view: Rect,
    minEdgePx: Float,
): PhotoCropRect {
    val bounds = bitmapDisplayBounds(imageW, imageH, containerW, containerH)
    val clamped = clampViewCropToImage(view, bounds, minEdgePx)
    fun normX(x: Float) = ((x - bounds.left) / bounds.width).coerceIn(0f, 1f)
    fun normY(y: Float) = ((y - bounds.top) / bounds.height).coerceIn(0f, 1f)
    val left = normX(clamped.left)
    val right = normX(clamped.right)
    val top = normY(clamped.top)
    val bottom = normY(clamped.bottom)
    val minNorm = (minEdgePx / minOf(bounds.width, bounds.height)).coerceAtMost(0.5f)
    return PhotoCropRect(
        left = minOf(left, right - minNorm),
        top = minOf(top, bottom - minNorm),
        right = maxOf(left + minNorm, right).coerceAtMost(1f),
        bottom = maxOf(top + minNorm, bottom).coerceAtMost(1f),
    )
}

enum class PhotoCropDragHandle { Move, TopLeft, TopRight, BottomLeft, BottomRight }

sealed class PhotoCropHit {
    data object Outside : PhotoCropHit()
    data class Handle(val handle: PhotoCropDragHandle) : PhotoCropHit()
}

fun photoCropHitHandle(
    viewCrop: Rect,
    at: androidx.compose.ui.geometry.Offset,
    touchRadius: Float,
): PhotoCropHit {
    val inside = at.x in viewCrop.left..viewCrop.right && at.y in viewCrop.top..viewCrop.bottom
    val corners = listOf(
        PhotoCropDragHandle.TopLeft to androidx.compose.ui.geometry.Offset(viewCrop.left, viewCrop.top),
        PhotoCropDragHandle.TopRight to androidx.compose.ui.geometry.Offset(viewCrop.right, viewCrop.top),
        PhotoCropDragHandle.BottomLeft to androidx.compose.ui.geometry.Offset(viewCrop.left, viewCrop.bottom),
        PhotoCropDragHandle.BottomRight to androidx.compose.ui.geometry.Offset(viewCrop.right, viewCrop.bottom),
    )
    val edgeX = (viewCrop.width / 3f).coerceAtMost(touchRadius * 2f)
    val edgeY = (viewCrop.height / 3f).coerceAtMost(touchRadius * 2f)
    val inCornerZone = corners.filter { (_, p) ->
        kotlin.math.abs(at.x - p.x) <= edgeX && kotlin.math.abs(at.y - p.y) <= edgeY
    }
    if (inCornerZone.isNotEmpty()) {
        val nearest = inCornerZone.minBy { (_, p) -> (p - at).getDistanceSquared() }
        return PhotoCropHit.Handle(nearest.first)
    }
    if (inside) return PhotoCropHit.Handle(PhotoCropDragHandle.Move)
    return PhotoCropHit.Outside
}

fun dragViewCrop(handle: PhotoCropDragHandle, start: Rect, drag: androidx.compose.ui.geometry.Offset): Rect =
    when (handle) {
        PhotoCropDragHandle.Move -> Rect(
            start.left + drag.x,
            start.top + drag.y,
            start.right + drag.x,
            start.bottom + drag.y,
        )
        PhotoCropDragHandle.TopLeft -> Rect(start.left + drag.x, start.top + drag.y, start.right, start.bottom)
        PhotoCropDragHandle.TopRight -> Rect(start.left, start.top + drag.y, start.right + drag.x, start.bottom)
        PhotoCropDragHandle.BottomLeft -> Rect(start.left + drag.x, start.top, start.right, start.bottom + drag.y)
        PhotoCropDragHandle.BottomRight -> Rect(start.left, start.top, start.right + drag.x, start.bottom + drag.y)
    }