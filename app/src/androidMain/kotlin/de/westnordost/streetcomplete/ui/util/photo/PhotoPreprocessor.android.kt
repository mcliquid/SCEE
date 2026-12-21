package de.westnordost.streetcomplete.ui.util.photo

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.source
import kotlinx.io.buffered
import kotlinx.io.readByteArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

private const val MAX_EDGE = 2576
private const val JPEG_QUALITY = 85

actual suspend fun decodePoiPhotoForDisplay(
    file: PlatformFile,
    rotationQuarterTurns: Int,
): PoiPhotoDisplayImage? = withContext(Dispatchers.Default) {
    val bytes = readPhotoBytes(file)
    var bitmap = decodeBitmap(bytes)
    val exifRotation = readExifRotation(bytes)
    val totalRotation = (exifRotation + rotationQuarterTurns * 90) % 360
    if (totalRotation != 0) bitmap = rotateBitmap(bitmap, totalRotation)
    PoiPhotoDisplayImage(bitmap.width, bitmap.height, bitmap)
}

actual suspend fun preparePhotoForAi(
    file: PlatformFile,
    rotationQuarterTurns: Int,
    crop: PhotoCropRect?,
): ByteArray = withContext(Dispatchers.Default) {
    val bytes = readPhotoBytes(file)
    var bitmap = decodeBitmap(bytes)
    val exifRotation = readExifRotation(bytes)
    val totalRotation = (exifRotation + rotationQuarterTurns * 90) % 360
    if (totalRotation != 0) {
        bitmap = rotateBitmap(bitmap, totalRotation)
    }
    val cropRect = crop ?: PhotoCropRect()
    bitmap = cropBitmap(bitmap, cropRect)
    bitmap = scaleDown(bitmap, MAX_EDGE)
    encodeJpegWithoutExif(bitmap)
}

private suspend fun readPhotoBytes(file: PlatformFile): ByteArray = file.source().buffered().use {
    require(!it.request(20L * 1024 * 1024 + 1)) { "Image exceeds 20 MiB" }
    it.readByteArray()
}

private fun decodeBitmap(bytes: ByteArray): Bitmap {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > 4096) sample *= 2
    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        ?: throw IllegalArgumentException("invalid image")
}

private fun readExifRotation(bytes: ByteArray): Int {
    val exif = ExifInterface(ByteArrayInputStream(bytes))
    return when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
}

private fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
    if (degrees == 0) return source
    val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
    val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    if (rotated != source) source.recycle()
    return rotated
}

private fun cropBitmap(source: Bitmap, crop: PhotoCropRect): Bitmap {
    val left = (crop.left * source.width).roundToInt().coerceIn(0, source.width - 1)
    val top = (crop.top * source.height).roundToInt().coerceIn(0, source.height - 1)
    val right = (crop.right * source.width).roundToInt().coerceIn(left + 1, source.width)
    val bottom = (crop.bottom * source.height).roundToInt().coerceIn(top + 1, source.height)
    val cropped = Bitmap.createBitmap(source, left, top, right - left, bottom - top)
    if (cropped != source) source.recycle()
    return cropped
}

private fun scaleDown(source: Bitmap, maxEdge: Int): Bitmap {
    val longest = max(source.width, source.height)
    if (longest <= maxEdge) return source
    val scale = maxEdge.toFloat() / longest
    val w = (source.width * scale).roundToInt().coerceAtLeast(1)
    val h = (source.height * scale).roundToInt().coerceAtLeast(1)
    val scaled = Bitmap.createScaledBitmap(source, w, h, true)
    if (scaled != source) source.recycle()
    return scaled
}

private fun encodeJpegWithoutExif(bitmap: Bitmap): ByteArray {
  val out = ByteArrayOutputStream()
    check(bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out))
    bitmap.recycle()
    return out.toByteArray()
}