package de.westnordost.streetcomplete.ui.util.photo

import android.app.Application
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagSession
import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagPhotoBackAction
import de.westnordost.streetcomplete.ui.poi_photo_ai.photoTagPhotoBackAction
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagResponse
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPoi
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.path
import io.github.vinceglb.filekit.initializer.FileKitInitializer
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PhotoTagAiTempFileAndroidTest {
    private val cache get() = RuntimeEnvironment.getApplication().cacheDir

    @Test fun replacementAndDismissalReleaseOnlyOwnedCaptures() {
        val gallery = File(cache, "gallery.jpg").apply { writeText("original") }
        val session = PhotoCameraSession(cache)
        val first = session.start()
        val second = session.start()
        assertFalse(first.exists())
        assertTrue(second.exists())
        session.close()
        session.close()
        assertFalse(second.exists())
        assertTrue(gallery.readText() == "original")
    }

    @Test fun startupCleansInterruptedCapturesOnly() {
        val abandoned = PhotoCameraSession(cache).start()
        val other = File(abandoned.parentFile, "other.jpg").apply { createNewFile() }
        PhotoCameraSession.cleanAbandoned(cache)
        assertFalse(abandoned.exists())
        assertTrue(other.exists())
    }

    @Test fun captureSurvivesBackFailureRetryAndCancelledReplacement() = runBlocking {
        FileKitInitializer().create(RuntimeEnvironment.getApplication())
        val session = PhotoTagSession()
        val file = session.startCapture(cache)
        val owned = File(file.path).apply { writeText("capture") }
        session.selectPhoto(file, true)
        var errors = 0
        session.startAnalysis(this, { error("network") }, { error("unexpected success") }, { errors++ }) { _, _, _ ->
            owned.readBytes()
        }
        assertEquals(PhotoTagPhotoBackAction.LeaveScreen, photoTagPhotoBackAction(session.analysis.busy))
        yield()
        assertEquals(1, errors)
        assertTrue(owned.exists())
        val cancelled = session.startCapture(cache)
        session.cancelCapture()
        assertFalse(File(cancelled.path).exists())
        assertTrue(owned.exists())
        var advanced = false
        session.startAnalysis(this, { bytes ->
            assertEquals("capture", bytes.decodeToString())
            PhotoTagResponse(pois = listOf(PhotoTagPoi("Tea", "", emptyList())))
        }, { advanced = true }, { error("retry failed") })
        yield()
        assertTrue(advanced)
        val gallery = File(cache, "original.jpg").apply { writeText("gallery") }
        session.selectPhoto(PlatformFile(gallery), false)
        assertFalse(owned.exists())
        session.close()
        assertEquals("gallery", gallery.readText())
        val last = PhotoTagSession()
        val capture = last.startCapture(cache)
        last.selectPhoto(capture, true)
        last.close()
        assertFalse(File(capture.path).exists())
    }
}
