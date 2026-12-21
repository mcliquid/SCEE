package de.westnordost.streetcomplete.ui.util.photo

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.readBytes

actual suspend fun preparePhotoForAi(
    file: PlatformFile,
    rotationQuarterTurns: Int,
    crop: PhotoCropRect?,
): ByteArray = error("Photo AI preprocessing is not available on desktop")

actual suspend fun decodePoiPhotoForDisplay(
    file: PlatformFile,
    rotationQuarterTurns: Int,
): PoiPhotoDisplayImage? = null