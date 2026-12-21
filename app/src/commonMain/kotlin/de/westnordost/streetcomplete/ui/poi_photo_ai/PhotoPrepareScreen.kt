package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.Button
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.ui.draw.scale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_button
import de.westnordost.streetcomplete.resources.poi_photo_ai_full_image
import de.westnordost.streetcomplete.resources.poi_photo_ai_reanalyze
import de.westnordost.streetcomplete.resources.poi_photo_ai_show_result
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_progress
import de.westnordost.streetcomplete.resources.poi_photo_ai_crop_hint
import de.westnordost.streetcomplete.resources.poi_photo_ai_image_error
import de.westnordost.streetcomplete.resources.poi_photo_ai_pick_camera
import de.westnordost.streetcomplete.resources.poi_photo_ai_pick_gallery
import de.westnordost.streetcomplete.resources.poi_photo_ai_rotate_ccw
import de.westnordost.streetcomplete.resources.poi_photo_ai_rotate_cw
import de.westnordost.streetcomplete.ui.util.photo.PhotoCropRect
import de.westnordost.streetcomplete.ui.util.photo.PoiPhotoDisplayImage
import de.westnordost.streetcomplete.ui.util.photo.decodePoiPhotoForDisplay
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PhotoPrepareScreen(
    session: PhotoAnalysisSession,
    rotationQuarterTurns: Int,
    crop: PhotoCropRect,
    onRotationChange: (Int) -> Unit,
    onCropChange: (PhotoCropRect) -> Unit,
    onPickGallery: () -> Unit,
    onTakePhoto: (() -> Unit)?,
    onAnalyze: () -> Unit,
    canAnalyze: Boolean,
    hasCachedResult: Boolean = false,
    analyzeErrorRes: StringResource? = null,
    modifier: Modifier = Modifier,
    decode: suspend (PlatformFile, Int) -> PoiPhotoDisplayImage? = ::decodePoiPhotoForDisplay,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colors.background)
            .safeDrawingPadding()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("photo_tag_prepare_root"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val file = session.selectedFile
        var image by remember(file, rotationQuarterTurns) { mutableStateOf<PoiPhotoDisplayImage?>(null) }
        var failed by remember(file, rotationQuarterTurns) { mutableStateOf(false) }
        LaunchedEffect(file, rotationQuarterTurns) {
            if (file == null) return@LaunchedEffect
            image = try {
                decode(file, rotationQuarterTurns)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            failed = image == null
        }
        if (file == null || failed) {
            if (failed) Text(stringResource(Res.string.poi_photo_ai_image_error), color = MaterialTheme.colors.error)
            if (onTakePhoto != null) {
                TextButton(onClick = onTakePhoto) { Text(stringResource(Res.string.poi_photo_ai_pick_camera)) }
            }
            TextButton(onClick = onPickGallery) { Text(stringResource(Res.string.poi_photo_ai_pick_gallery)) }
            return@Column
        }
        val display = image
        if (display == null) {
            CircularProgressIndicator()
            return@Column
        }
        val busy = session.busy
        Text(stringResource(Res.string.poi_photo_ai_crop_hint), style = MaterialTheme.typography.body2)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PhotoCropEditor(
                display,
                crop,
                onCropChange,
                enabled = !busy,
                modifier = Modifier.fillMaxSize(),
            )
        }
        val fullSelected = crop.left <= 0.01f && crop.top <= 0.01f && crop.right >= 0.99f && crop.bottom >= 0.99f
        Row(
            Modifier.fillMaxWidth().testTag("photo_tag_prepare_toolbar"),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { onRotationChange((rotationQuarterTurns + 3) % 4) },
                enabled = !busy,
                modifier = Modifier.defaultMinSize(48.dp).testTag("photo_tag_tool_rotate_ccw"),
            ) {
                Icon(
                    painterResource(Res.drawable.ic_undo_24),
                    stringResource(Res.string.poi_photo_ai_rotate_ccw),
                )
            }
            IconButton(
                onClick = { onRotationChange((rotationQuarterTurns + 1) % 4) },
                enabled = !busy,
                modifier = Modifier.defaultMinSize(48.dp).testTag("photo_tag_tool_rotate_cw"),
            ) {
                Icon(
                    painterResource(Res.drawable.ic_undo_24),
                    stringResource(Res.string.poi_photo_ai_rotate_cw),
                    modifier = Modifier.scale(-1f, 1f),
                )
            }
            IconButton(
                onClick = { onCropChange(PhotoCropRect()) },
                enabled = !busy && !fullSelected,
                modifier = Modifier.defaultMinSize(48.dp).testTag("photo_tag_tool_reset_crop"),
            ) {
                Icon(
                    painterResource(Res.drawable.ic_clear_24),
                    stringResource(Res.string.poi_photo_ai_full_image),
                )
            }
            if (onTakePhoto != null) {
                IconButton(
                    onClick = onTakePhoto,
                    enabled = !busy,
                    modifier = Modifier.defaultMinSize(48.dp).testTag("photo_tag_tool_camera"),
                ) {
                    Icon(
                        painterResource(Res.drawable.ic_camera_measure_24),
                        stringResource(Res.string.poi_photo_ai_pick_camera),
                    )
                }
            }
            IconButton(
                onClick = onPickGallery,
                enabled = !busy,
                modifier = Modifier.defaultMinSize(48.dp).testTag("photo_tag_tool_gallery"),
            ) {
                Icon(
                    painterResource(Res.drawable.ic_add_photo_24),
                    stringResource(Res.string.poi_photo_ai_pick_gallery),
                )
            }
        }
        analyzeErrorRes?.let {
            Text(
                stringResource(it),
                color = MaterialTheme.colors.error,
                modifier = Modifier.fillMaxWidth().testTag("photo_tag_analyze_error"),
            )
        }
        if (busy) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator()
                Text(stringResource(Res.string.poi_photo_ai_analyze_progress))
            }
        } else {
            val label = when {
                hasCachedResult -> Res.string.poi_photo_ai_show_result
                session.jpeg != null -> Res.string.poi_photo_ai_reanalyze
                else -> Res.string.poi_photo_ai_analyze_button
            }
            Button(
                onClick = onAnalyze,
                modifier = Modifier.fillMaxWidth().testTag("photo_tag_analyze_button"),
                enabled = canAnalyze || hasCachedResult,
            ) {
                Text(stringResource(label))
            }
        }
    }
}
