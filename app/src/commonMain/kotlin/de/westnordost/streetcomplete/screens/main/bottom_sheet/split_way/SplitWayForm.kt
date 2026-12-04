package de.westnordost.streetcomplete.screens.main.bottom_sheet.split_way

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.ContentAlpha
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.osm.edits.split_way.SplitAtLinePosition
import de.westnordost.streetcomplete.data.osm.edits.split_way.SplitAtPoint
import de.westnordost.streetcomplete.data.osm.edits.split_way.SplitPolylineAtPosition
import de.westnordost.streetcomplete.data.osm.geometry.ElementPointGeometry
import de.westnordost.streetcomplete.data.osm.geometry.ElementPolylinesGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osm.mapdata.Way
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.ic_check_32
import de.westnordost.streetcomplete.resources.ok
import de.westnordost.streetcomplete.resources.quest_split_way_many_splits_confirmation_description
import de.westnordost.streetcomplete.resources.scissors_cut
import de.westnordost.streetcomplete.resources.scissors_cut_preview
import de.westnordost.streetcomplete.screens.main.bottom_sheet.scissorsPainter
import de.westnordost.streetcomplete.ui.common.FloatingOkButton
import de.westnordost.streetcomplete.ui.common.NonPredictiveBackHandler
import de.westnordost.streetcomplete.ui.common.bottom_sheet.BottomSheetFormScaffold
import de.westnordost.streetcomplete.ui.common.dialogs.AreYouSureDialog
import de.westnordost.streetcomplete.ui.common.dialogs.ConfirmDiscardDialog
import de.westnordost.streetcomplete.screens.main.map.validMapMetersPerDp
import de.westnordost.streetcomplete.ui.common.quest.LocalMapMetersPerDp
import de.westnordost.streetcomplete.ui.common.quest.LocalMapRotation
import de.westnordost.streetcomplete.ui.common.quest.LocalMapMarkersCallback
import de.westnordost.streetcomplete.ui.common.quest.Marker
import de.westnordost.streetcomplete.ui.common.quest.OnMap
import de.westnordost.streetcomplete.ui.ktx.toPx
import de.westnordost.streetcomplete.ui.util.rememberSerializable
import de.westnordost.streetcomplete.util.ktx.toPosition
import de.westnordost.streetcomplete.util.math.distanceTo
import de.westnordost.streetcomplete.util.math.getSplitAt
import de.westnordost.streetcomplete.util.math.initialBearingTo
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

const val SPLIT_WAY_SNAP_TARGET_TAG = "split_way_snap_target"

/** Form that lets the user split an OSM way */
@Composable
fun SplitWayForm(
    onConfirmed: (splits: List<SplitPolylineAtPosition>) -> Unit,
    onDismiss: () -> Unit,
    mapPosition: LatLon?,
    way: Way,
    wayGeometry: ElementPolylinesGeometry,
    modifier: Modifier = Modifier,
    requiredCuts: Int? = null,
    contextMarkers: List<Marker> = emptyList(),
    instruction: String? = null,
    confirmLabel: String? = null,
    additionalMarkers: (suspend (List<SplitPolylineAtPosition>) -> List<Marker>)? = null,
) {
    val prefs: Preferences = koinInject()
    val mapMarkersCallback = LocalMapMarkersCallback.current
    val initialBackground = rememberSaveable { prefs.getString(Prefs.THEME_BACKGROUND, "MAP") }
    val restoreBackgroundAndDismiss = {
        if (prefs.getString(Prefs.THEME_BACKGROUND, "MAP") != initialBackground) {
            prefs.putString(Prefs.THEME_BACKGROUND, initialBackground)
        }
        onDismiss()
    }

    var confirmManySplits by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    var cuts by rememberSerializable { mutableStateOf(emptyList<Pair<SplitPolylineAtPosition, Float>>()) }

    val metersPerDp = validMapMetersPerDp(LocalMapMetersPerDp.current)
    val minDistanceToOtherCuts = metersPerDp?.let { (it * 24).dp.toPx().toDouble() }
    val maxDistanceToCrosshair = metersPerDp?.let { (it * 24).dp.toPx().toDouble() }
    val snapToVertexDistance = metersPerDp?.let { (it * 12).dp.toPx().toDouble() }

    val scissorsPosition = remember(mapPosition, maxDistanceToCrosshair, snapToVertexDistance) {
        if (mapPosition == null || maxDistanceToCrosshair == null || snapToVertexDistance == null) null
        else wayGeometry.polylines.first().getSplitAt(
            position = mapPosition,
            maxDistance = maxDistanceToCrosshair,
            snapToVertexDistance = snapToVertexDistance,
        )
    }
    val scissorsAngle = remember(scissorsPosition) {
        (when (scissorsPosition) {
            is SplitAtLinePosition -> scissorsPosition.pos1.initialBearingTo(scissorsPosition.pos2)
            is SplitAtPoint -> {
                val way = wayGeometry.polylines.first()
                val index = way.indexOfFirst { it == scissorsPosition.pos }
                val pos2 = way.getOrNull(index + 1)
                if (pos2 != null) scissorsPosition.pos.initialBearingTo(pos2) else null
            }
            null -> null
        }?.toFloat() ?: 0f) + 90f
    }

    val hasChanges = cuts.isNotEmpty()
    val isFormComplete = if (requiredCuts != null) cuts.size == requiredCuts else cuts.size >= if (way.isClosed) 2 else 1
    val canSplitHere = scissorsPosition != null
        && (requiredCuts == null || cuts.size < requiredCuts)
        && minDistanceToOtherCuts != null
        && cuts.all { scissorsPosition.pos.distanceTo(it.first.pos) >= minDistanceToOtherCuts }

    val snipAnimation = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    fun dismiss() {
        if (hasChanges) {
            confirmDiscard = true
        } else {
            restoreBackgroundAndDismiss()
        }
    }

    LaunchedEffect(cuts, contextMarkers) {
        mapMarkersCallback?.invoke(
            contextMarkers + (additionalMarkers?.invoke(cuts.map { it.first }) ?: emptyList()) + cuts.map { Marker(ElementPointGeometry(it.first.pos), Res.drawable.scissors_cut) }
        )
    }

    NonPredictiveBackHandler { dismiss() }

    val mapRotation = LocalMapRotation.current
    OnMap {
        if (scissorsPosition != null) {
            Image(
                painter = painterResource(Res.drawable.scissors_cut_preview),
                contentDescription = null,
                modifier = Modifier
                    .placedAt(scissorsPosition.pos.toPosition())
                    .rotate(scissorsAngle - mapRotation)
            )
        }
        for (position in cuts) {
            Image(
                painter = painterResource(Res.drawable.scissors_cut),
                contentDescription = null,
                modifier = Modifier
                    .placedAt(position.first.pos.toPosition())
                    .rotate(position.second - mapRotation)
            )
        }
        if (snipAnimation.value != 0f && scissorsPosition != null) {
            Image(
                painter = scissorsPainter(snipAnimation.value),
                contentDescription = null,
                modifier = Modifier
                    .placedAt(scissorsPosition.pos.toPosition())
                    .graphicsLayer {
                        val a = scissorsAngle - mapRotation
                        val r = a * PI / 180f
                        val x = (-96 + 96 * snipAnimation.value).dp.toPx()
                        translationX = (x * sin(r)).toFloat()
                        translationY = (x * -cos(r)).toFloat()
                        rotationZ = a
                    }
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // The way is snapped to the center of the map (see Crosshair()), so as long as it is not
        // within reach, show the snip preview there, dimmed, as a hint where to move the way to
        if (scissorsPosition == null) {
            Image(
                painter = painterResource(Res.drawable.scissors_cut_preview),
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag(SPLIT_WAY_SNAP_TARGET_TAG),
                alpha = ContentAlpha.medium
            )
        }

        BottomSheetFormScaffold(
            onDismissRequest = ::dismiss,
            keyboardDismissEnabled = !confirmDiscard,
            content = {
                if (instruction != null) Text(instruction, Modifier.padding(12.dp))
                SplitWayFormContent(
                    onClickCancel = ::dismiss,
                    canCutHere = canSplitHere,
                    onCut = {
                        if (scissorsPosition != null) {
                            scope.launch {
                                snipAnimation.animateTo(1f)
                                snipAnimation.animateTo(0f)
                            }

                            cuts = cuts.toMutableList().also {
                                it.add(Pair(scissorsPosition, scissorsAngle))
                            }
                        }
                    },
                    hasCuts = cuts.isNotEmpty(),
                    onUndo = { cuts = cuts.toMutableList().also { it.removeLastOrNull() } },
                )
            },
            fab = {
                FloatingOkButton(
                    visible = isFormComplete,
                    onClick = {
                        if (cuts.size > 2) {
                            confirmManySplits = true
                        } else {
                            onConfirmed(cuts.map { it.first })
                        }
                    },
                    modifier = Modifier.padding(8.dp),
                    content = {
                        if (confirmLabel != null) Text(confirmLabel, Modifier.padding(horizontal = 16.dp))
                        else Icon(painterResource(Res.drawable.ic_check_32), stringResource(Res.string.ok))
                    },
                )
            }
        )
    }

    if (confirmManySplits) {
        AreYouSureDialog(
            onDismissRequest = { confirmManySplits = false },
            onConfirmed = { onConfirmed(cuts.map { it.first }) },
            text = { Text(stringResource(Res.string.quest_split_way_many_splits_confirmation_description)) }
        )
    }

    if (confirmDiscard) {
        ConfirmDiscardDialog(
            onDismissRequest = { confirmDiscard = false },
            onConfirmed = { restoreBackgroundAndDismiss() },
        )
    }
}
