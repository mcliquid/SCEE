package de.westnordost.streetcomplete.quests.surface_colour

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import com.cheonjaeung.compose.grid.SimpleGridCells
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.surface_colour.RoadCyclewaySurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.RoadCyclewaySurfaceColourPart
import de.westnordost.streetcomplete.osm.surface_colour.RoadSide
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColour
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.canApplyRoadCyclewaySurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.resolveRoadCyclewaySurfaceColourParts
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.ui.common.dialogs.SimpleItemSelectDialog
import de.westnordost.streetcomplete.ui.common.quest.AnswerItem
import de.westnordost.streetcomplete.ui.common.quest.LocalMapRotation
import de.westnordost.streetcomplete.ui.common.quest.LocalMapTilt
import de.westnordost.streetcomplete.ui.common.quest.QuestForm
import de.westnordost.streetcomplete.ui.common.street_side_select.Side
import de.westnordost.streetcomplete.ui.common.street_side_select.StreetSideForm
import de.westnordost.streetcomplete.ui.util.rememberSerializable
import de.westnordost.streetcomplete.util.math.getOrientationOrZero
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun AddRoadAttachedCyclewaySurfaceColourForm(
    on: (QuestAction<RoadCyclewaySurfaceColourAnswer>) -> Unit,
    element: Element,
    geometry: ElementGeometry,
    countryInfo: CountryInfo,
) {
    val parts = remember(element) { resolveRoadCyclewaySurfaceColourParts(element.tags) }
    val openParts = parts.filter { it.needsSurvey }
    var draft by rememberSerializable(element) { mutableStateOf(RoadCyclewaySurfaceColourAnswer()) }
    // sides for which a colour is currently being selected in the dialog
    var selectingSides by remember(element) { mutableStateOf<List<RoadSide>>(emptyList()) }
    // sides for which an other colour is currently being entered
    var otherColourSides by remember(element) { mutableStateOf<List<RoadSide>>(emptyList()) }

    fun withColour(answer: RoadCyclewaySurfaceColourAnswer, sides: List<RoadSide>, colour: SurfaceColourAnswer?) =
        sides.fold(answer) { acc, side -> acc.with(side, colour) }

    val singlePart = openParts.singleOrNull()
    if (otherColourSides.isEmpty() && singlePart != null) {
        // only one side to answer: selecting a colour answers immediately
        QuestForm(
            on = on,
            isComplete = false,
            onClickOk = {},
            title = stringResource(Res.string.quest_roadAttachedCyclewaySurfaceColour_title) + " — " + sideLabel(singlePart.side),
            otherAnswers = {
                listOf(AnswerItem(stringResource(Res.string.quest_surfaceColour_other)) {
                    otherColourSides = listOf(singlePart.side)
                })
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RoadCyclewaySides(parts, draft, geometry, countryInfo, onClickSide = {})
                SurfaceColourSelect(
                    onSelect = { on(Answer(RoadCyclewaySurfaceColourAnswer().with(singlePart.side, SurfaceColourAnswer.of(it)))) },
                    suppressShortcuts = { otherColourSides.isNotEmpty() },
                )
            }
        }
    } else if (otherColourSides.isEmpty()) {
        QuestForm(
            on = on,
            isComplete = canApplyRoadCyclewaySurfaceColourAnswer(draft, parts),
            onClickOk = { on(Answer(draft)) },
            otherAnswers = {
                listOf(AnswerItem(stringResource(Res.string.quest_surfaceColour_other)) {
                    otherColourSides = openParts.map { it.side }
                })
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RoadCyclewaySides(parts, draft, geometry, countryInfo) { side -> selectingSides = listOf(side) }
                for (part in openParts) {
                    val value = draft[part.side]
                    OutlinedButton(
                        onClick = { selectingSides = listOf(part.side) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (value != null) SurfaceColourSwatch(value.value, size = 32.dp)
                            Column {
                                Text(sideLabel(part.side))
                                Text(
                                    value?.let { surfaceColourLabel(it.value) }
                                        ?: stringResource(Res.string.quest_surfaceColour_unanswered)
                                )
                            }
                        }
                    }
                    if (value != null) {
                        TextButton(onClick = { draft = draft.with(part.side, null) }) {
                            Text(stringResource(Res.string.quest_surfaceColour_clear, sideLabel(part.side)))
                        }
                    }
                }
                TextButton(onClick = { selectingSides = openParts.map { it.side } }) {
                    Text(stringResource(Res.string.quest_surfaceColour_same_both))
                }
            }
        }
    }

    if (selectingSides.isNotEmpty() && otherColourSides.isEmpty()) {
        val sides = selectingSides
        SimpleItemSelectDialog(
            onDismissRequest = { selectingSides = emptyList() },
            columns = SimpleGridCells.Fixed(SURFACE_COLOURS_PER_ROW),
            items = SURFACE_COLOUR_GRID_OPTIONS,
            onSelected = { option ->
                when (option) {
                    is SurfaceColourGridOption.Preset ->
                        draft = withColour(draft, sides, SurfaceColourAnswer.of(option.colour))
                    SurfaceColourGridOption.Custom -> {
                        selectingSides = emptyList()
                        otherColourSides = sides
                    }
                }
            },
            itemContent = { option ->
                when (option) {
                    is SurfaceColourGridOption.Preset -> SurfaceColourItem(option.colour)
                    SurfaceColourGridOption.Custom -> Text(
                        stringResource(Res.string.quest_surfaceColour_other),
                        modifier = Modifier.padding(8.dp),
                    )
                }
            },
        )
    }

    if (otherColourSides.isNotEmpty()) {
        val sides = otherColourSides
        OtherSurfaceColourDialog(
            onDismissRequest = { otherColourSides = emptyList() },
            onConfirm = { colour ->
                otherColourSides = emptyList()
                if (singlePart != null) {
                    on(Answer(RoadCyclewaySurfaceColourAnswer().with(singlePart.side, colour)))
                } else {
                    draft = withColour(draft, sides, colour)
                }
            },
        )
    }
}

@Composable
private fun sideLabel(side: RoadSide): String = stringResource(
    when (side) {
        RoadSide.LEFT -> Res.string.quest_surfaceColour_left
        RoadSide.RIGHT -> Res.string.quest_surfaceColour_right
    }
)

/** Street side illustration with the cycle lane / track of each side and its (answered or already
 *  tagged) colour. Left and right follow the OSM way direction, shown by the arrow. */
@Composable
private fun RoadCyclewaySides(
    parts: List<RoadCyclewaySurfaceColourPart>,
    draft: RoadCyclewaySurfaceColourAnswer,
    geometry: ElementGeometry,
    countryInfo: CountryInfo,
    onClickSide: (RoadSide) -> Unit,
) {
    val left = parts.find { it.side == RoadSide.LEFT }
    val right = parts.find { it.side == RoadSide.RIGHT }
    val orientation = remember(geometry) { geometry.getOrientationOrZero() }
    val rotation = LocalMapRotation.current
    fun valueOf(part: RoadCyclewaySurfaceColourPart?): String? =
        part?.let { draft[it.side]?.value ?: it.existingValue }

    Column {
        Text(stringResource(Res.string.quest_partSmoothness_direction))
        Box(Modifier.fillMaxWidth().height(160.dp)) {
            StreetSideForm(
                value = Sides(valueOf(left), valueOf(right)),
                onValueChanged = {},
                getIllustrationPainter = { _, side ->
                    val part = if (side == Side.LEFT) left else right
                    painterResource(illustrationOf(part, countryInfo.isLeftHandTraffic))
                },
                onClickSide = { side ->
                    val part = if (side == Side.LEFT) left else right
                    if (part?.needsSurvey == true) onClickSide(part.side)
                },
                geometryRotation = orientation,
                mapRotation = rotation,
                mapTilt = LocalMapTilt.current,
                isLeftHandTraffic = countryInfo.isLeftHandTraffic,
                isLeftSideEnabled = left?.needsSurvey == true,
                isRightSideEnabled = right?.needsSurvey == true,
                isLeftSideVisible = left != null,
                isRightSideVisible = right != null,
                getCenterOverlay = { value, _ ->
                    if (value != null) {
                        SurfaceColourSwatch(value, size = 40.dp)
                    } else {
                        Image(
                            painterResource(Res.drawable.floating_question),
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                },
            )
            Image(
                painterResource(Res.drawable.map_oneway_arrow),
                contentDescription = stringResource(Res.string.quest_partSmoothness_direction),
                modifier = Modifier.align(Alignment.Center).size(20.dp, 36.dp).rotate(orientation - rotation),
            )
        }
    }
}

private fun illustrationOf(part: RoadCyclewaySurfaceColourPart?, isLeftHandTraffic: Boolean) = when {
    part?.infrastructure == "track" ->
        if (isLeftHandTraffic) Res.drawable.cycleway_track_l else Res.drawable.cycleway_track
    else ->
        if (isLeftHandTraffic) Res.drawable.cycleway_lane_white_l else Res.drawable.cycleway_lane_white
}
