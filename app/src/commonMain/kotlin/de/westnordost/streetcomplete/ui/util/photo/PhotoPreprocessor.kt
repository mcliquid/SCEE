package de.westnordost.streetcomplete.ui.util.photo

import io.github.vinceglb.filekit.PlatformFile

/** EXIF-aware crop + JPEG without metadata (max edge 2576 px, Q=85). */
data class PhotoCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    init {
        require(left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f)
        require(right > left && bottom > top)
    }
}

expect suspend fun preparePhotoForAi(
    file: PlatformFile,
    rotationQuarterTurns: Int,
    crop: PhotoCropRect?,
): ByteArray

/** Display-only decode (EXIF + quarter turns), no crop/scale/JPEG re-encode. */
expect suspend fun decodePoiPhotoForDisplay(
    file: PlatformFile,
    rotationQuarterTurns: Int,
): PoiPhotoDisplayImage?

data class PoiPhotoDisplayImage(val width: Int, val height: Int, val platform: Any)