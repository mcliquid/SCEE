package de.westnordost.streetcomplete.quests.surface_colour

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColour
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.normalizeOtherSurfaceColourInput
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.ui.common.TextField2
import de.westnordost.streetcomplete.ui.common.dialogs.AlertDialog
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Selectable colours, `none` first so that it is the most prominent answer. */
val SELECTABLE_SURFACE_COLOURS: List<SurfaceColour> = SurfaceColour.entries.toList()

/** One grid option in [SimpleItemSelectDialog] for surface colours. `Custom` is not nullable so
 *  selection is always delivered to [onSelected] (the dialog ignores null items). */
sealed interface SurfaceColourGridOption {
    data class Preset(val colour: SurfaceColour) : SurfaceColourGridOption
    data object Custom : SurfaceColourGridOption
}

val SURFACE_COLOUR_GRID_OPTIONS: List<SurfaceColourGridOption> =
    SELECTABLE_SURFACE_COLOURS.map(SurfaceColourGridOption::Preset) + SurfaceColourGridOption.Custom

internal const val OTHER_SURFACE_COLOUR_INPUT_TAG = "other_surface_colour_input"

val SurfaceColour.titleRes: StringResource get() = when (this) {
    SurfaceColour.NONE -> Res.string.quest_surfaceColour_none
    SurfaceColour.RED -> Res.string.quest_surfaceColour_red
    SurfaceColour.GREEN -> Res.string.quest_surfaceColour_green
    SurfaceColour.BLUE -> Res.string.quest_surfaceColour_blue
    SurfaceColour.YELLOW -> Res.string.quest_surfaceColour_yellow
    SurfaceColour.WHITE -> Res.string.quest_surfaceColour_white
    SurfaceColour.GREY -> Res.string.quest_surfaceColour_grey
    SurfaceColour.BLACK -> Res.string.quest_surfaceColour_black
    SurfaceColour.BROWN -> Res.string.quest_surfaceColour_brown
    SurfaceColour.ORANGE -> Res.string.quest_surfaceColour_orange
}

/** Display label of a (possibly custom) colour value */
@Composable
fun surfaceColourLabel(value: String): String =
    SurfaceColour.fromOsmValue(value)?.let { stringResource(it.titleRes) } ?: value

/** Display colour of an osm colour value, if it is a known one or a hex code */
internal fun displayColorOf(value: String): Color? {
    val hex = SurfaceColour.fromOsmValue(value)?.hexValue ?: value
    val digits = when {
        Regex("#[0-9a-fA-F]{6}").matches(hex) -> hex.substring(1)
        Regex("#[0-9a-fA-F]{3}").matches(hex) -> hex.substring(1).map { "$it$it" }.joinToString("")
        else -> return null
    }
    return Color((digits.toLong(16) or 0xff000000L).toInt())
}

/** Colour swatch for a surface colour. `none` is drawn as an empty, struck-through square so that it
 *  is clearly distinguishable from grey and black. White and black always get a visible border. */
@Composable
fun SurfaceColourSwatch(
    value: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
) {
    val shape = RoundedCornerShape(8.dp)
    val outline = MaterialTheme.colors.onSurface.copy(alpha = 0.5f)
    val fill = displayColorOf(value)
    Box(
        modifier
            .size(size)
            .clip(shape)
            .then(if (fill != null) Modifier.background(fill) else Modifier)
            .border(1.5.dp, outline, shape)
    ) {
        if (value == SurfaceColour.NONE.osmValue) {
            Canvas(Modifier.fillMaxSize().padding(size / 6)) {
                drawLine(
                    color = outline,
                    start = Offset(0f, this.size.height),
                    end = Offset(this.size.width, 0f),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        } else if (fill == null) {
            // custom colour name without known display colour
            Text("?", Modifier.align(Alignment.Center), color = outline)
        }
    }
}

/** Grid item for a surface colour: swatch with label */
@Composable
fun SurfaceColourItem(colour: SurfaceColour, modifier: Modifier = Modifier) {
    val label = stringResource(colour.titleRes)
    Column(
        modifier = modifier.padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SurfaceColourSwatch(colour.osmValue)
        Text(
            text = label,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.caption.copy(hyphens = Hyphens.Auto),
            modifier = Modifier.padding(2.dp),
        )
    }
}

/** Dialog to enter a colour that is not one of the [SELECTABLE_SURFACE_COLOURS] */
@Composable
fun OtherSurfaceColourDialog(
    onDismissRequest: () -> Unit,
    onConfirm: (SurfaceColourAnswer) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val normalized = normalizeOtherSurfaceColourInput(text)

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(Res.string.quest_surfaceColour_other)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.quest_surfaceColour_other_hint))
                TextField2(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.testTag(OTHER_SURFACE_COLOUR_INPUT_TAG),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                )
                if (normalized != null) {
                    SurfaceColourSwatch(normalized.value, size = 32.dp)
                }
            }
        },
        buttonRow = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(Res.string.cancel))
            }
            TextButton(
                onClick = { normalized?.let(onConfirm) },
                enabled = normalized != null,
            ) {
                Text(stringResource(Res.string.ok))
            }
        },
    )
}
