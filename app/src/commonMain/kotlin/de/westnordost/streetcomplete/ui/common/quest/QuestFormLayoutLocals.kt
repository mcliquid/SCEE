package de.westnordost.streetcomplete.ui.common.quest

import androidx.compose.runtime.compositionLocalOf

/**
 * When true (default), quest/overlay answer bars are pinned below the scroll area so dropdown menus
 * are not clipped on device. Host UI tests may set false so [DropdownMenu] popups stay testable.
 */
val LocalPinQuestAnswerBarOutsideScroll = compositionLocalOf { true }