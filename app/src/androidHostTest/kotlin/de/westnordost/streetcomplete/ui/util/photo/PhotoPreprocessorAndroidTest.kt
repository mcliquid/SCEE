package de.westnordost.streetcomplete.ui.util.photo

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.initializer.FileKitInitializer
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.ByteArrayInputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PhotoPreprocessorAndroidTest {

    @Before
    fun initFileKit() {
        FileKitInitializer().create(RuntimeEnvironment.getApplication())
    }

    @Test fun `exif rotation scale metadata strip and crop`() = runBlocking {
        val src = Bitmap.createBitmap(3200, 400, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.RED)
        val scratch = File.createTempFile("poi_photo_ai_", ".jpg")
        scratch.outputStream().use { out ->
            src.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        ExifInterface(scratch.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "48/1,8/1,30/100")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "11/1,34/1,0/100")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
            saveAttributes()
        }
        val file = PlatformFile(scratch)

        val full = preparePhotoForAi(file, rotationQuarterTurns = 0, crop = null)
        val fullBitmap = decodeJpeg(full)
        assertEquals(322, fullBitmap.width)
        assertEquals(2576, fullBitmap.height)
        assertNoExifMetadata(full)
        assertJpegQualityRange(full)

        val cropped = preparePhotoForAi(
            file,
            rotationQuarterTurns = 0,
            crop = PhotoCropRect(left = 0.25f, top = 0.25f, right = 0.75f, bottom = 0.75f),
        )
        val croppedBitmap = decodeJpeg(cropped)
        assertTrue(croppedBitmap.width < fullBitmap.width)
        assertTrue(croppedBitmap.height < fullBitmap.height)
        assertNoExifMetadata(cropped)
    }

    @Test fun `oversized input rejected before decoding`() = runBlocking {
        val file = File.createTempFile("photo_limit", ".jpg")
        try {
            java.io.RandomAccessFile(file, "rw").use { it.setLength(20L * 1024 * 1024 + 1) }
            val error = kotlin.test.assertFailsWith<IllegalArgumentException> {
                preparePhotoForAi(PlatformFile(file), 0, null)
            }
            assertEquals("Image exceeds 20 MiB", error.message)
            val previewError = kotlin.test.assertFailsWith<IllegalArgumentException> {
                decodePoiPhotoForDisplay(PlatformFile(file), 0)
            }
            assertEquals(error.message, previewError.message)
        } finally {
            file.delete()
        }
    }

    private fun decodeJpeg(bytes: ByteArray): Bitmap =
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: error("decode failed")

    private fun assertNoExifMetadata(jpeg: ByteArray) {
        assertFalse(jpeg.containsExifApp1Segment())
        val exif = ExifInterface(ByteArrayInputStream(jpeg))
        assertTrue(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE).isNullOrBlank())
        assertTrue(exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE).isNullOrBlank())
    }

    private fun ByteArray.containsExifApp1Segment(): Boolean {
        val magic = "Exif\u0000\u0000".encodeToByteArray()
        for (i in 0..size - magic.size) {
            if (magic.indices.all { this[i + it] == magic[it] }) return true
        }
        return false
    }

    private fun assertJpegQualityRange(jpeg: ByteArray) {
        // Re-encoded output should be smaller than an oversized high-quality source of similar pixels.
        val huge = ByteArrayOutputStream()
        Bitmap.createBitmap(3200, 400, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 95, huge)
        assertTrue(jpeg.size < huge.size())
    }
}