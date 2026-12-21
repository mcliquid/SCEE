package de.westnordost.streetcomplete.ui.util.photo

/** Rotate normalized crop with the image by 90°. */
fun PhotoCropRect.rotated(clockwise: Boolean): PhotoCropRect =
    if (clockwise) {
        PhotoCropRect(1f - bottom, left, 1f - top, right)
    } else {
        PhotoCropRect(top, 1f - right, bottom, 1f - left)
    }