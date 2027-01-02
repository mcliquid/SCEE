package de.westnordost.streetcomplete.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.MaterialTheme
import androidx.compose.material.ProvideTextStyle
import androidx.compose.material.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.ui.theme.veryLargeInput
import de.westnordost.streetcomplete.util.locale.TimeFormatElements
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Layout regressions for multi-column wheels (shared with android host Robolectric suite). */
class WheelPickerLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `time picker 24h fits narrow width and minute wheel is usable`() {
        val elements = TimeFormatElements.of(Locale("de"))
        compose.setContent {
            val state = rememberTimePickerState(15, 30, is12Hour = false)
            MaterialTheme {
                Box(Modifier.width(320.dp).testTag("pickerContainer")) {
                    Column(Modifier.padding(horizontal = 24.dp).fillMaxWidth()) {
                        ProvideTextStyle(MaterialTheme.typography.veryLargeInput) {
                            TimePicker(state, elements, visibleAdjacentItems = 2)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val container = compose.onNodeWithTag("pickerContainer").fetchSemanticsNode().boundsInRoot
        compose.assertPickerRowFits(container, "15", "30")
    }

    @Test fun `single wheel picker honors fillMaxWidth`() {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(280.dp).testTag("pickerContainer")) {
                    WheelPicker(
                        items = listOf("Alpha", "Beta"),
                        modifier = Modifier.fillMaxWidth(),
                        state = rememberWheelPickerState(0),
                        requestFocus = true,
                    ) { Text(it) }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Alpha").assertIsDisplayed()
        val pickerWidth = compose.onNodeWithTag("pickerContainer").fetchSemanticsNode().boundsInRoot.width
        val expectedMin = with(compose.density) { 270.dp.toPx() }
        assertTrue(pickerWidth >= expectedMin)
    }

    private fun ComposeContentTestRule.assertPickerRowFits(container: androidx.compose.ui.geometry.Rect, vararg labels: String) {
        val nodes = labels.flatMap { onAllNodesWithText(it).fetchSemanticsNodes() }
        assertTrue(nodes.isNotEmpty())
        assertTrue(nodes.minOf { it.boundsInRoot.left } >= container.left - 1f)
        assertTrue(nodes.maxOf { it.boundsInRoot.right } <= container.right + 1f)
        val hourRight = onAllNodesWithText(labels[0]).fetchSemanticsNodes().maxOf { it.boundsInRoot.right }
        assertTrue("hour column must not span the full picker width", hourRight < container.right - 40f)
    }
}