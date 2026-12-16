package de.westnordost.streetcomplete.ui.common.dialogs

import androidx.compose.material.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.assertEquals

class AreYouSureDialogQuestConfirmationDesktopTest {
    @get:Rule val compose = createComposeRule()
    private val preferences = inMemoryPrefs()
    private val koin = koinApplication {
        modules(module { single<Preferences> { preferences } })
    }

    @After fun close() = koin.close()

    @Test fun `skips dialog when preference enabled on desktop`() {
        preferences.skipQuestAnswerConfirmations = true
        var confirms = 0
        compose.setContent {
            KoinIsolatedContext(koin) {
                MaterialTheme {
                    AreYouSureDialog(
                        onDismissRequest = {},
                        onConfirmed = { confirms++ },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Are you sure?").assertDoesNotExist()
        assertEquals(1, confirms)
    }
}