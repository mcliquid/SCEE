package de.westnordost.streetcomplete.quests.surface_colour

import androidx.compose.material.CircularProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.ContentAlpha
import androidx.compose.material.LocalContentAlpha
import androidx.compose.material.LocalTextStyle
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.osmquests.Action
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuest
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuestSource
import de.westnordost.streetcomplete.osm.surface_colour.resolveCyclewaySurfaceColourTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import androidx.compose.ui.unit.dp
import com.cheonjaeung.compose.grid.SimpleGridCells
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.osm.surface_colour.CyclewaySurfaceColourKind
import de.westnordost.streetcomplete.osm.surface_colour.CyclewaySurfaceColourTarget
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColour
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColourAnswer
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.ui.common.item_select.ItemSelectGridWithShortcutHints
import de.westnordost.streetcomplete.ui.common.quest.AnswerItem
import de.westnordost.streetcomplete.ui.common.quest.QuestForm
import de.westnordost.streetcomplete.ui.common.quest.QuestFormKeyboardLayer
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Number of colour items per row: `none` + three colours in the first row */
internal const val SURFACE_COLOURS_PER_ROW = 4

@Composable
fun AddCyclewaySurfaceColourQuestForm(
    on: (QuestAction<SurfaceColourAnswer>) -> Unit,
    element: Element,
    geometry: ElementGeometry,
) {
    val quests: OsmQuestSource = koinInject()
    var target by remember(element.id, element.type, element.timestampEdited) {
        mutableStateOf<CyclewaySurfaceColourTarget?>(null)
    }
    var loading by remember(element.id, element.type, element.timestampEdited) { mutableStateOf(true) }
    var dismissed by remember(element.id, element.type, element.timestampEdited) { mutableStateOf(false) }
    LaunchedEffect(element.id, element.type, element.timestampEdited) {
        val resolved = withContext(Dispatchers.IO) {
            val probe = OsmQuest(AddCyclewaySurfaceColour(), element.type, element.id, geometry)
            if (quests.getValidated(probe) == null) {
                null
            } else {
                resolveCyclewaySurfaceColourTarget(element.tags)
            }
        }
        loading = false
        if (resolved == null) {
            if (!dismissed) {
                dismissed = true
                on(Action.Dismiss)
            }
        } else {
            target = resolved
        }
    }
    val selected = target
    if (selected == null) {
        QuestForm(on = on, isComplete = false, onClickOk = {}) {
            if (loading) CircularProgressIndicator()
        }
    } else {
        AddCyclewaySurfaceColourForm(on, selected)
    }
}

@Composable
fun AddCyclewaySurfaceColourForm(
    on: (QuestAction<SurfaceColourAnswer>) -> Unit,
    target: CyclewaySurfaceColourTarget,
) {
    var showOtherDialog by remember { mutableStateOf(false) }

    QuestForm(
        on = on,
        // selecting a colour answers immediately, there is no OK button
        isComplete = false,
        onClickOk = {},
        title = stringResource(surfaceColourTitle(target)),
        otherAnswers = {
            listOf(AnswerItem(stringResource(Res.string.quest_surfaceColour_other)) { showOtherDialog = true })
        },
    ) {
        SurfaceColourSelect(
            onSelect = { on(Answer(SurfaceColourAnswer.of(it))) },
            suppressShortcuts = { showOtherDialog },
        )
    }

    if (showOtherDialog) {
        OtherSurfaceColourDialog(
            onDismissRequest = { showOtherDialog = false },
            onConfirm = { colour ->
                showOtherDialog = false
                on(Answer(colour))
            },
        )
    }
}

/** Grid of the selectable surface colours, `none` first. Selecting a colour answers immediately.
 *  On desktop, the digits 1–9 select the colours in grid order. */
@Composable
internal fun SurfaceColourSelect(
    onSelect: (SurfaceColour) -> Unit,
    modifier: Modifier = Modifier,
    suppressShortcuts: () -> Boolean = { false },
) {
    QuestFormKeyboardLayer(
        numberedOptions = { SELECTABLE_SURFACE_COLOURS.take(9).map { colour -> { onSelect(colour) } } },
        suppressShortcuts = suppressShortcuts,
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(
            LocalContentAlpha provides ContentAlpha.medium,
            LocalTextStyle provides MaterialTheme.typography.body2
        ) {
            Text(stringResource(Res.string.quest_roofShape_select_one))
        }
        ItemSelectGridWithShortcutHints(
            columns = SimpleGridCells.Fixed(SURFACE_COLOURS_PER_ROW),
            items = SELECTABLE_SURFACE_COLOURS,
            selectedItem = null,
            onSelect = { if (it != null) onSelect(it) },
            modifier = Modifier.fillMaxWidth(),
            itemContent = { SurfaceColourItem(it) },
        )
    }
}

internal fun surfaceColourTitle(target: CyclewaySurfaceColourTarget): StringResource = when (target.kind) {
    CyclewaySurfaceColourKind.SEGREGATED_CYCLE_PART -> Res.string.quest_surfaceColour_segregated_crossing_title
    CyclewaySurfaceColourKind.SHARED_PATH -> Res.string.quest_surfaceColour_shared_title
    CyclewaySurfaceColourKind.CYCLEWAY -> Res.string.quest_surfaceColour_title
}
