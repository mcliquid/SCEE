package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import kotlin.test.assertTrue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_button
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_error_rate_limit
import de.westnordost.streetcomplete.resources.poi_photo_ai_image_error
import de.westnordost.streetcomplete.resources.poi_photo_ai_pick_camera
import de.westnordost.streetcomplete.resources.poi_photo_ai_pick_gallery
import de.westnordost.streetcomplete.ui.util.photo.PhotoCropRect
import de.westnordost.streetcomplete.ui.util.photo.PoiPhotoDisplayImage
import io.github.vinceglb.filekit.PlatformFile
import org.jetbrains.compose.resources.stringResource
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

class PhotoPrepareScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun firstCameraResultAndGalleryReplacementUpdateTheScreenWithoutOtherStateChanges() {
        val session = PhotoAnalysisSession()
        val camera = PlatformFile("camera.jpg")
        val gallery = PlatformFile("gallery.jpg")
        var analyze = ""
        var pick = ""
        var retry = ""
        var failure = ""
        var calls = 0
        compose.setContent {
            analyze = stringResource(Res.string.poi_photo_ai_analyze_button)
            pick = stringResource(Res.string.poi_photo_ai_pick_gallery)
            retry = stringResource(Res.string.poi_photo_ai_pick_camera)
            failure = stringResource(Res.string.poi_photo_ai_image_error)
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PhotoPrepareScreen(
                    session = session,
                    rotationQuarterTurns = 0,
                    crop = PhotoCropRect(),
                    onRotationChange = {},
                    onCropChange = {},
                    onTakePhoto = { session.select(camera) },
                    onPickGallery = { session.select(gallery) },
                    onAnalyze = { calls++ },
                    canAnalyze = true,
                    decode = { file, _ ->
                        if (file == gallery) error("unreadable image")
                        PoiPhotoDisplayImage(640, 480, Unit)
                    },
                )
            }
        }
        compose.onNodeWithText(analyze).assertDoesNotExist()
        compose.runOnIdle { session.select(camera) }
        compose.onNodeWithText(analyze).performScrollTo()
        assertEquals(0, calls)
        compose.onNodeWithTag("photo_tag_tool_gallery").performClick()
        compose.onNodeWithText(failure).assertExists()
        compose.onNodeWithText(analyze).assertDoesNotExist()
        compose.onNodeWithText(retry).performClick()
        compose.onNodeWithText(analyze).performScrollTo().performClick()
        assertEquals(1, calls)
    }

    @Test fun cropCornerTracksMultipleMovesAcrossRecompositions() {
        var crop by mutableStateOf(PhotoCropRect())
        val image = PoiPhotoDisplayImage(300, 300, Unit)
        compose.setContent {
            PhotoCropEditor(image, crop, { crop = it }, Modifier.size(300.dp).testTag("crop"))
        }
        val editor = compose.onNodeWithTag("crop")
        editor.performTouchInput {
            down(Offset(3f, 3f))
            moveTo(Offset(width * 0.2f, height * 0.2f))
        }
        compose.waitForIdle()
        editor.performTouchInput {
            moveTo(Offset(width * 0.4f, height * 0.4f))
            up()
        }
        compose.runOnIdle {
            assertTrue(crop.left in 0.3f..0.45f && crop.top in 0.3f..0.45f, crop.toString())
            assertEquals(1f, crop.right)
            assertEquals(1f, crop.bottom)
        }
        val beforeMove = crop
        editor.performTouchInput {
            down(Offset(width * 0.7f, height * 0.7f))
            moveTo(Offset(width * 0.9f, height * 0.9f))
            up()
        }
        compose.runOnIdle { assertEquals(beforeMove, crop) }
    }

    @Test fun analyzeErrorResourceIsShown() {
        val session = PhotoAnalysisSession()
        session.select(PlatformFile("camera.jpg"))
        var rateLimit = ""
        compose.setContent {
            rateLimit = stringResource(Res.string.poi_photo_ai_analyze_error_rate_limit)
            PhotoPrepareScreen(
                session = session,
                rotationQuarterTurns = 0,
                crop = PhotoCropRect(),
                onRotationChange = {},
                onCropChange = {},
                onTakePhoto = null,
                onPickGallery = {},
                onAnalyze = {},
                canAnalyze = true,
                analyzeErrorRes = Res.string.poi_photo_ai_analyze_error_rate_limit,
                decode = { _, _ -> PoiPhotoDisplayImage(640, 480, Unit) },
            )
        }
        compose.onNodeWithText(rateLimit).assertExists()
        compose.onNodeWithTag("photo_tag_analyze_error").assertExists()
    }
}
