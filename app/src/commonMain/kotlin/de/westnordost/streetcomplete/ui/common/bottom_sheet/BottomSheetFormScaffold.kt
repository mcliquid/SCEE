package de.westnordost.streetcomplete.ui.common.bottom_sheet

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.cancel
import de.westnordost.streetcomplete.ui.common.BackIcon
import de.westnordost.streetcomplete.ui.common.CloseFormIcon
import de.westnordost.streetcomplete.ui.common.speech_bubble.SpeechBubble
import de.westnordost.streetcomplete.ui.showsPersistentQuestFormCloseButton
import de.westnordost.streetcomplete.ui.common.quest.LocalQuestFormKeyboardScope
import de.westnordost.streetcomplete.ui.common.quest.LocalQuestFormKeyboardShortcutsEnabled
import de.westnordost.streetcomplete.ui.common.quest.QuestFormKeyboardScope
import de.westnordost.streetcomplete.ui.common.quest.questFormKeyboardShortcuts
import androidx.compose.runtime.CompositionLocalProvider
import de.westnordost.streetcomplete.ui.supportsQuestFormEscapeDismiss
import org.jetbrains.compose.resources.stringResource
import de.westnordost.streetcomplete.ui.common.speech_bubble.SpeechBubbleArrowDirection
import de.westnordost.streetcomplete.ui.common.speech_bubble.SpeechBubbleNoArrow
import de.westnordost.streetcomplete.ui.ktx.fadingVerticalScrollEdges
import de.westnordost.streetcomplete.ui.ktx.isLandscape
import de.westnordost.streetcomplete.ui.ktx.toPx
import de.westnordost.streetcomplete.ui.theme.Dimensions

/** Override in tests to simulate desktop form chrome without relying on [showsPersistentQuestFormCloseButton]. */
internal val LocalPersistentQuestFormCloseButton = compositionLocalOf { showsPersistentQuestFormCloseButton() }

/** Override in tests to simulate desktop Escape dismiss. */
internal val LocalQuestFormEscapeDismiss = compositionLocalOf { supportsQuestFormEscapeDismiss() }

/** A [BottomSheet] form that features a [header] at the top, below, a [note], then below, a
 * vertically nested scrollable [content]. Optionally, there can be a [fab] (floating action button)
 * in the bottom end corner. */
@Composable
fun BottomSheetFormScaffold(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    /** Pinned below the scrollable [content] inside the main speech bubble (e.g. quest answer bar). */
    footer: @Composable (() -> Unit)? = null,
    /** When false, e.g. while a discard-confirmation dialog is open on top of the form. */
    keyboardDismissEnabled: Boolean = true,
    header: @Composable (() -> Unit)? = null,
    /** Placed to the left of the header speech bubble (e.g. hide quest). */
    headerLeading: @Composable (() -> Unit)? = null,
    fab: @Composable (() -> Unit)? = null,
    fab2: @Composable (() -> Unit)? = null,
    note: @Composable (() -> Unit)? = null,
    fixme: @Composable (() -> Unit)? = null,
    elevation: Dp = 4.dp,
    initialState: BottomSheetState =
        if (LocalWindowInfo.current.isLandscape) BottomSheetState.Expanded
        else BottomSheetState.Collapsed,
    peekHeight: Dp = Dimensions.getQuestFormPeekHeight(LocalWindowInfo.current)
) {
    val windowInfo = LocalWindowInfo.current

    var bottomSheetHeightPx by remember { mutableIntStateOf(0) }
    val peekHeightPx = peekHeight.toPx()
    val showDragHandle by remember { derivedStateOf { bottomSheetHeightPx > peekHeightPx } }

    var bottomSheetTopPx by remember { mutableFloatStateOf(Float.NaN) }
    val showBackButtonEarlyPx = 56.dp.toPx()
    val showBackButton by remember { derivedStateOf { bottomSheetTopPx <= showBackButtonEarlyPx } }
    val persistentCloseButton = LocalPersistentQuestFormCloseButton.current
    val showCloseButton by remember {
        derivedStateOf {
            shouldShowBottomSheetCloseButton(showBackButton, persistentCloseButton)
        }
    }
    val closeButtonLabel = stringResource(Res.string.cancel)
    val escapeDismissEnabled = keyboardDismissEnabled && LocalQuestFormEscapeDismiss.current
    val keyboardShortcutsEnabled = LocalQuestFormKeyboardShortcutsEnabled.current
    val keyboardScope = remember { QuestFormKeyboardScope() }
    val escapeFocusRequester = remember { FocusRequester() }
    LaunchedEffect(escapeDismissEnabled, keyboardShortcutsEnabled) {
        if (escapeDismissEnabled || keyboardShortcutsEnabled) escapeFocusRequester.requestFocus()
    }

    // Keep the sheet's drag bounds above the keyboard, including when collapsed.
    CompositionLocalProvider(LocalQuestFormKeyboardScope provides keyboardScope) {
        Box(modifier = modifier
            .imePadding()
            .sizeIn(maxWidth = Dimensions.getMaxQuestFormWidth(windowInfo))
            .questFormKeyboardShortcuts(
                enabled = keyboardShortcutsEnabled,
                scope = keyboardScope,
                escapeEnabled = escapeDismissEnabled,
                escapeFocusRequester = escapeFocusRequester,
                onEscapeDismiss = onDismissRequest,
            )
        ) {
        BottomSheet(
            initialState = initialState,
            peekHeight = peekHeight,
            onPositionChanged = { bottomSheetTopPx = it },
            modifier = Modifier.safeDrawingPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { bottomSheetHeightPx = it.height },
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (header != null || showCloseButton) {
                    val headerBubble: @Composable (Modifier) -> Unit = { bubbleModifier ->
                        SpeechBubble(
                            elevation = elevation,
                            arrowDirection = SpeechBubbleArrowDirection.Top,
                            arrowPlacementBias = 0.1f,
                            modifier = bubbleModifier,
                            contentPadding =
                                PaddingValues(start = 4.dp, top = 8.dp, end = 16.dp, bottom = 12.dp),
                            content = {
                                Column(Modifier.fillMaxWidth()) {
                                    if (showDragHandle) {
                                        BottomSheetDragHandle(Modifier.padding(bottom = 8.dp))
                                    } else {
                                        Spacer(Modifier.size(4.dp))
                                    }
                                    Row {
                                        AnimatedContent(showCloseButton) { visible ->
                                            if (visible) {
                                                IconButton(
                                                    onClick = onDismissRequest,
                                                    modifier = Modifier
                                                        .padding(end = 12.dp)
                                                        .semantics { contentDescription = closeButtonLabel },
                                                ) {
                                                    if (persistentCloseButton) CloseFormIcon() else BackIcon()
                                                }
                                            } else {
                                                Spacer(Modifier.size(12.dp))
                                            }
                                        }

                                        if (header != null) {
                                            Box(Modifier.weight(1f)) { header() }
                                        }
                                    }
                                }
                            }
                        )
                    }
                    if (headerLeading != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(Modifier.padding(start = 8.dp, end = 4.dp)) {
                                headerLeading()
                            }
                            headerBubble(
                                Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                        }
                    } else {
                        headerBubble(
                            Modifier
                                .padding(horizontal = 8.dp)
                                .fillMaxWidth()
                        )
                    }
                }

                if (note != null) {
                    SpeechBubbleNoArrow(
                        elevation = elevation,
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .fillMaxWidth(),
                    ) {
                        note()
                    }
                }

                if (fixme != null) {
                    SpeechBubbleNoArrow(
                        elevation = elevation,
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .fillMaxWidth(),
                    ) {
                        fixme()
                    }
                }

                SpeechBubbleNoArrow(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = elevation,
                    contentPadding = PaddingValues.Zero
                ) {
                    val scrollState = rememberScrollState()
                    if (footer == null) {
                        Box(
                            modifier = Modifier
                                .fadingVerticalScrollEdges(scrollState, 32.dp)
                                .verticalScroll(scrollState),
                            content = { content() },
                        )
                    } else {
                        Column(Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    // the footer is measured first: content taller than the sheet
                                    // scrolls instead of pushing the footer (menus) out of view
                                    .weight(1f, fill = false)
                                    .fillMaxWidth()
                                    .fadingVerticalScrollEdges(scrollState, 32.dp)
                                    .verticalScroll(scrollState),
                                content = { content() },
                            )
                            footer()
                        }
                    }
                }
            }
        }
        if (fab != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .safeDrawingPadding()
                    .padding(8.dp),
                content = { fab() }
            )
        }
        if (fab2 != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .safeDrawingPadding()
                    .padding(horizontal = 8.dp, vertical = 32.dp),
                content = { fab2() }
            )
        }
        }
    }
}

@Composable
private fun ColumnScope.BottomSheetDragHandle(
    modifier: Modifier = Modifier,
) {
    Box(modifier
        .size(40.dp, 4.dp)
        .background(
            color = MaterialTheme.colors.onSurface.copy(alpha = 0.16f),
            shape = RoundedCornerShape(4.dp)
        )
        .align(Alignment.CenterHorizontally)
    )
}
