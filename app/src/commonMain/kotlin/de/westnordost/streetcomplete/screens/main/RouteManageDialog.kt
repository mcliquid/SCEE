package de.westnordost.streetcomplete.screens.main

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ContentAlpha
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.LocalContentAlpha
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.screens.main.map.layers.RouteStartColor
import de.westnordost.streetcomplete.screens.main.map.layers.RouteStopColor
import de.westnordost.streetcomplete.ui.common.dialogs.ScrollableAlertDialog
import de.westnordost.streetcomplete.util.ktx.format
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Moves the stop at [index] by [delta] places; out-of-range moves leave the list unchanged. */
fun <T> List<T>.movedBy(index: Int, delta: Int): List<T> {
    val target = index + delta
    if (index !in indices || target !in indices) return this
    return toMutableList().apply { add(target, removeAt(index)) }
}

/** Compact list of start, numbered stops and destination. Stops can be removed and reordered in
 *  a draft; [onPlan] applies the draft with one recalculation, dismissing discards it. Start and
 *  destination are changed on the map. */
@Composable
fun RouteManageDialog(
    waypoints: RouteWaypoints,
    onDismissRequest: () -> Unit,
    onPlan: (stops: List<LatLon>) -> Unit,
) {
    var stops by remember(waypoints) { mutableStateOf(waypoints.stops) }
    ScrollableAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(Res.string.route_manage)) },
        content = {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WaypointRow(
                    marker = { StartMarker() },
                    title = stringResource(Res.string.route_waypoint_start),
                    subtitle = if (waypoints.startFromLocation) stringResource(Res.string.route_waypoint_current_location)
                        else waypoints.start.toDisplayString(),
                )
                stops.forEachIndexed { index, stop ->
                    WaypointRow(
                        marker = { StopMarker(index + 1) },
                        title = stringResource(Res.string.route_waypoint_stop, index + 1),
                        subtitle = stop.toDisplayString(),
                    ) {
                        IconButton(onClick = { stops = stops.movedBy(index, -1) }, enabled = index > 0) {
                            Icon(painterResource(Res.drawable.ic_up_24), stringResource(Res.string.route_stop_move_up))
                        }
                        IconButton(onClick = { stops = stops.movedBy(index, +1) }, enabled = index < stops.lastIndex) {
                            Icon(painterResource(Res.drawable.ic_down_24), stringResource(Res.string.route_stop_move_down))
                        }
                        IconButton(onClick = { stops = stops.filterIndexed { i, _ -> i != index } }) {
                            Icon(painterResource(Res.drawable.ic_clear_24), stringResource(Res.string.route_stop_remove))
                        }
                    }
                }
                WaypointRow(
                    marker = { Image(painterResource(Res.drawable.route_destination_flag), null, Modifier.size(24.dp)) },
                    title = stringResource(Res.string.route_waypoint_destination),
                    subtitle = waypoints.destination.toDisplayString(),
                )
            }
        },
        buttonRow = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(Res.string.cancel)) }
            TextButton(onClick = { onPlan(stops) }) { Text(stringResource(Res.string.route_manage_plan)) }
        },
    )
}

@Composable
private fun WaypointRow(
    marker: @Composable () -> Unit,
    title: String,
    subtitle: String,
    actions: @Composable () -> Unit = {},
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colors.onSurface.copy(alpha = 0.06f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { marker() }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(title, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                CompositionLocalProvider(LocalContentAlpha provides ContentAlpha.medium) {
                    Text(subtitle, style = MaterialTheme.typography.body2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            actions()
        }
    }
}

@Composable
private fun StartMarker() {
    Box(Modifier.size(20.dp).background(RouteStartColor, CircleShape).border(2.5.dp, Color.White, CircleShape))
}

@Composable
private fun StopMarker(number: Int) {
    Box(
        Modifier.size(24.dp).background(RouteStopColor, CircleShape).border(2.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text("$number", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

private fun LatLon.toDisplayString(): String = "${latitude.format(5)}, ${longitude.format(5)}"
