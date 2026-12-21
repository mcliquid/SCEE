package de.westnordost.streetcomplete.ui.common.bottom_sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import de.westnordost.streetcomplete.ui.common.quest.LocalLastMapClick
import de.westnordost.streetcomplete.ui.common.quest.MapClick
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type

/** Whether the header shows a close/back control (swipe-expanded back arrow or persistent desktop close). */
internal fun shouldShowBottomSheetCloseButton(
    swipeExpandedBackVisible: Boolean,
    persistentCloseButton: Boolean,
): Boolean = swipeExpandedBackVisible || persistentCloseButton

internal fun isQuestFormDismissEscapeKey(event: KeyEvent): Boolean =
    event.type == KeyEventType.KeyDown && event.key == Key.Escape

/** Whether a map click should open the discard prompt (one-shot per click timestamp). */
internal fun shouldDismissOnMapClick(
    clickTimestamp: Long,
    minClickTimestamp: Long,
    consumedAfterMs: Long,
): Boolean = clickTimestamp > minClickTimestamp && clickTimestamp > consumedAfterMs

/** Dismiss when the user clicks the map, same as [de.westnordost.streetcomplete.ui.common.quest.QuestForm]. */
@Composable
internal fun BottomSheetMapClickDismissEffect(
    enabled: Boolean,
    onDismiss: () -> Unit,
    onClickMap: (MapClick) -> Boolean = { false },
    minClickTimestamp: Long = 0L,
) {
    val lastMapClick = LocalLastMapClick.current
    var consumedAfterMs by remember { mutableLongStateOf(minClickTimestamp) }
    LaunchedEffect(minClickTimestamp) {
        if (minClickTimestamp > consumedAfterMs) consumedAfterMs = minClickTimestamp
    }
    LaunchedEffect(lastMapClick, enabled) {
        if (!enabled) return@LaunchedEffect
        val click = lastMapClick ?: return@LaunchedEffect
        if (!shouldDismissOnMapClick(click.timestamp, minClickTimestamp, consumedAfterMs)) return@LaunchedEffect
        if (onClickMap(click)) return@LaunchedEffect
        consumedAfterMs = click.timestamp
        onDismiss()
    }
}

/** Desktop quest-form Escape; uses bubbling [onKeyEvent] so popups and dialogs can consume Esc first. */
internal fun Modifier.questFormEscapeDismiss(
    enabled: Boolean,
    focusRequester: FocusRequester,
    onDismiss: () -> Unit,
): Modifier = if (!enabled) {
    this
} else {
    focusRequester(focusRequester)
        .focusable()
        .onKeyEvent { event ->
            if (isQuestFormDismissEscapeKey(event)) {
                onDismiss()
                true
            } else {
                false
            }
        }
}
