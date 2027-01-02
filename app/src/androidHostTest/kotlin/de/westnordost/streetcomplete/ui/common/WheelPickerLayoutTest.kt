package de.westnordost.streetcomplete.ui.common

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.MaterialTheme
import androidx.compose.material.ProvideTextStyle
import androidx.compose.material.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.ui.theme.veryLargeInput
import de.westnordost.streetcomplete.util.locale.DateFormatElements
import de.westnordost.streetcomplete.util.locale.TimeFormatElements
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WheelPickerLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `time picker 24h fits narrow width and minute wheel is usable`() {
        val elements = TimeFormatElements.of(Locale("de"))
        lateinit var state: TimePickerState
        compose.setContent {
            state = rememberTimePickerState(15, 30, is12Hour = false)
            MaterialTheme {
                Box(Modifier.width(320.dp).testTag("pickerContainer")) {
                    Column(Modifier.padding(horizontal = 24.dp).fillMaxWidth()) {
                        ProvideTextStyle(MaterialTheme.typography.veryLargeInput) {
                            TimePicker(
                                state = state,
                                timeFormatElements = elements,
                                visibleAdjacentItems = 2,
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val container = compose.onNodeWithTag("pickerContainer").fetchSemanticsNode().boundsInRoot
        assertTimePickerFits(compose, container, hourLabel = "15", minuteLabel = "30")
        compose.clickWheelItem("45", container, preferRightmost = true)
        compose.waitForIdle()
        assertTrue(state.minute == 45)
    }

    @Test fun `time picker 12h shows am pm and minute within bounds`() {
        val elements = TimeFormatElements.of(Locale("en-US"))
        lateinit var state: TimePickerState
        compose.setContent {
            state = rememberTimePickerState(10, 30, is12Hour = true)
            MaterialTheme {
                Box(Modifier.width(320.dp).testTag("pickerContainer")) {
                    Column(Modifier.padding(horizontal = 24.dp).fillMaxWidth()) {
                        ProvideTextStyle(MaterialTheme.typography.veryLargeInput) {
                            TimePicker(
                                state = state,
                                timeFormatElements = elements,
                                visibleAdjacentItems = 2,
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val container = compose.onNodeWithTag("pickerContainer").fetchSemanticsNode().boundsInRoot
        assertFullyVisibleHorizontally(compose, elements.clock12!!.am, container)
        assertTimePickerFits(compose, container, hourLabel = "10", minuteLabel = "30")
        compose.clickWheelItem("15", container, preferRightmost = true)
        compose.waitForIdle()
        assertTrue(state.minute == 15)
    }

    @Test fun `time picker allowAfterMidnight keeps minute visible`() {
        val elements = TimeFormatElements.of(Locale("de"))
        lateinit var state: TimePickerState
        compose.setContent {
            state = rememberTimePickerState(22, 0, is12Hour = false, allowAfterMidnight = true)
            MaterialTheme {
                Box(Modifier.width(320.dp).testTag("pickerContainer")) {
                    ProvideTextStyle(MaterialTheme.typography.veryLargeInput) {
                        TimePicker(state, elements, visibleAdjacentItems = 2)
                    }
                }
            }
        }
        compose.waitForIdle()
        val container = compose.onNodeWithTag("pickerContainer").fetchSemanticsNode().boundsInRoot
        assertTimePickerFits(compose, container, hourLabel = "22", minuteLabel = "00")
        compose.clickWheelItem("24", container, preferRightmost = false)
        compose.waitForIdle()
        assertTrue(state.hour == 24)
    }

    @Test fun `time picker with large font scale fits narrow width`() {
        val elements = TimeFormatElements.of(Locale("de"))
        compose.setContent {
            val state = rememberTimePickerState(10, 0, is12Hour = false)
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 1.5f)) {
                MaterialTheme {
                    Box(Modifier.width(320.dp).testTag("pickerContainer")) {
                        ProvideTextStyle(MaterialTheme.typography.veryLargeInput) {
                            TimePicker(state, elements, visibleAdjacentItems = 2)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val container = compose.onNodeWithTag("pickerContainer").fetchSemanticsNode().boundsInRoot
        assertTimePickerFits(compose, container, hourLabel = "10", minuteLabel = "00")
    }

    @Test fun `date picker wheels fit narrow width`() {
        val elements = DateFormatElements.of(null)
        compose.setContent {
            val state = rememberDatePickerState(LocalDate(2024, Month.JUNE, 15))
            MaterialTheme {
                Box(Modifier.width(320.dp).testTag("pickerContainer")) {
                    ProvideTextStyle(MaterialTheme.typography.veryLargeInput) {
                        DatePicker(state, elements, visibleAdjacentItems = 2)
                    }
                }
            }
        }
        compose.waitForIdle()
        val container = compose.onNodeWithTag("pickerContainer").fetchSemanticsNode().boundsInRoot
        val nodes = compose.onAllNodesWithText("2024").fetchSemanticsNodes() +
            compose.onAllNodesWithText("15").fetchSemanticsNodes()
        assertTrue(nodes.any { it.boundsInRoot.right <= container.right + 1f })
        assertTrue(nodes.maxOf { it.boundsInRoot.right } < container.right - 20f)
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
        assertTrue("picker should span most of the container", pickerWidth >= expectedMin)
    }

    private fun assertTimePickerFits(
        rule: ComposeContentTestRule,
        container: Rect,
        hourLabel: String,
        minuteLabel: String,
    ) {
        rule.assertPickerRowFits(container, hourLabel, minuteLabel)
    }

    private fun assertFullyVisibleHorizontally(
        rule: ComposeContentTestRule,
        text: String,
        container: Rect,
    ) {
        val node = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
        assertTrue(node.left >= container.left - 1f)
        assertTrue(node.right <= container.right + 1f)
    }

    private fun ComposeContentTestRule.assertPickerRowFits(container: Rect, vararg labels: String) {
        val nodes = labels.flatMap { onAllNodesWithText(it).fetchSemanticsNodes() }
        assertTrue(nodes.isNotEmpty())
        assertTrue(nodes.minOf { it.boundsInRoot.left } >= container.left - 1f)
        assertTrue(nodes.maxOf { it.boundsInRoot.right } <= container.right + 1f)
        val hourRight = onAllNodesWithText(labels[0]).fetchSemanticsNodes().maxOf { it.boundsInRoot.right }
        assertTrue("hour column must not span the full picker width", hourRight < container.right - 40f)
    }

    private fun ComposeContentTestRule.clickWheelItem(
        label: String,
        container: Rect,
        preferRightmost: Boolean,
    ) {
        val nodes = onAllNodesWithText(label).fetchSemanticsNodes()
        val target = if (preferRightmost) {
            nodes.maxBy { it.boundsInRoot.left }
        } else {
            nodes.minBy { kotlin.math.abs(it.boundsInRoot.center.y - container.center.y) }
        }
        onRoot().performTouchInput { click(target.boundsInRoot.center) }
    }
}