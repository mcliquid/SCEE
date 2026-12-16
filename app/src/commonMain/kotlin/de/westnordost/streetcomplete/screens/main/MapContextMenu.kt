package de.westnordost.streetcomplete.screens.main

import androidx.compose.material.DropdownMenu
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpOffset
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.ui.common.DropdownMenuItem
import org.jetbrains.compose.resources.stringResource

/** Dropdown menu shown when long-pressing on the map. */
@Composable
fun MapContextMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onClickCreateNote: () -> Unit,
    onClickCreateTrack: () -> Unit,
    onClickOpenLocation: () -> Unit,
    onClickAddNode: () -> Unit,
    onClickInsertNode: () -> Unit,
    onClickRouteHere: () -> Unit,
    onClickRouteFromHere: () -> Unit,
    onClickAddStop: () -> Unit,
    canAddStop: Boolean,
    onClickRemoveRoute: () -> Unit,
    canRemoveRoute: Boolean,
    isOpenLocationAvailable: Boolean,
    isExpertMode: Boolean,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset.Zero
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
    ) {
        DropdownMenuItem(onClick = { onDismissRequest(); onClickRouteFromHere() }) {
            Text(stringResource(Res.string.route_from_here))
        }
        DropdownMenuItem(onClick = { onDismissRequest(); onClickRouteHere() }) {
            Text(stringResource(Res.string.route_here))
        }
        if (canAddStop) {
            DropdownMenuItem(onClick = { onDismissRequest(); onClickAddStop() }) {
                Text(stringResource(Res.string.route_add_stop))
            }
        }
        if (canRemoveRoute) {
            DropdownMenuItem(onClick = { onDismissRequest(); onClickRemoveRoute() }) {
                Text(stringResource(Res.string.route_remove))
            }
        }
        DropdownMenuItem(onClick = { onDismissRequest(); onClickCreateNote() }) {
            Text(stringResource(Res.string.map_btn_create_note))
        }
        DropdownMenuItem(onClick = { onDismissRequest(); onClickCreateTrack() }) {
            Text(stringResource(Res.string.map_btn_create_track))
        }
        if (isOpenLocationAvailable) {
            DropdownMenuItem(onClick = { onDismissRequest(); onClickOpenLocation() }) {
                Text(stringResource(Res.string.action_open_location))
            }
        }
        if (isExpertMode) {
            DropdownMenuItem(onClick = { onDismissRequest(); onClickAddNode() }) {
                Text(stringResource(Res.string.create_poi))
            }
            DropdownMenuItem(onClick = { onDismissRequest(); onClickInsertNode() }) {
                Text(stringResource(Res.string.insert_node))
            }
        }
    }
}
