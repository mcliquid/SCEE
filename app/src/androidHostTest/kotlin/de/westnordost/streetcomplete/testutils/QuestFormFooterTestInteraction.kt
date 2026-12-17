package de.westnordost.streetcomplete.testutils

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performClick

/** Clicks controls in the pinned quest/overlay answer footer (outside [verticalScroll]). */
fun SemanticsNodeInteraction.performQuestFormFooterClick(): SemanticsNodeInteraction = performClick()