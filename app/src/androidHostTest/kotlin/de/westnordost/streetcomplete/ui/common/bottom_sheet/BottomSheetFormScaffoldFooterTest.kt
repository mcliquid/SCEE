package de.westnordost.streetcomplete.ui.common.bottom_sheet

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The pinned footer (answer bar, "Uh…" and more menus) stays visible below content that is taller
 *  than the sheet: the content scrolls, the footer is not pushed out */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS")
class BottomSheetFormScaffoldFooterTest {
    @get:Rule val compose = createComposeRule()

    private fun show(rows: Int) {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(360.dp, 640.dp)) {
                    BottomSheetFormScaffold(
                        onDismissRequest = {},
                        initialState = BottomSheetState.Expanded,
                        header = { Text("Title") },
                        content = { Column { repeat(rows) { Text("Row $it") } } },
                        footer = { Text("Footer menu") },
                    )
                }
            }
        }
    }

    @Test fun `footer stays visible below tall content`() {
        show(rows = 200)
        compose.onNodeWithText("Footer menu").assertIsDisplayed().assertHeightIsAtLeast(1.dp)
        // the content itself scrolls
        compose.onNodeWithText("Row 199").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Footer menu").assertIsDisplayed()
    }

    @Test fun `footer directly below short content`() {
        show(rows = 2)
        compose.onNodeWithText("Row 1").assertIsDisplayed()
        compose.onNodeWithText("Footer menu").assertIsDisplayed()
    }
}
