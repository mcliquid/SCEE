package de.westnordost.streetcomplete.ui.common.dialogs

import android.app.Application
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS")
class AreYouSureDialogQuestConfirmationTest {
    @get:Rule val compose = createComposeRule()
    private val preferences = inMemoryPrefs()
  private val koin = koinApplication {
        modules(module { single<Preferences> { preferences } })
    }

    @After fun close() = koin.close()

    @Test fun `shows dialog when skip disabled`() {
        preferences.skipQuestAnswerConfirmations = false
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
        compose.onNodeWithText("Are you sure?").assertExists()
        assertEquals(0, confirms)
    }

    @Test fun `confirm runs callback once when skip disabled`() {
        preferences.skipQuestAnswerConfirmations = false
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
        compose.onNodeWithText("Yes, I am sure").performClick()
        compose.waitForIdle()
        assertEquals(1, confirms)
    }

    @Test fun `cancel does not confirm when skip disabled`() {
        preferences.skipQuestAnswerConfirmations = false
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
        compose.onNodeWithText("I will check").performClick()
        compose.waitForIdle()
        assertEquals(0, confirms)
    }

    @Test fun `skips dialog and confirms once when skip enabled`() {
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

    @Test fun `preference change applies without recomposing parent`() {
        preferences.skipQuestAnswerConfirmations = false
        var show by mutableStateOf(false)
        var confirms = 0
        compose.setContent {
            KoinIsolatedContext(koin) {
                MaterialTheme {
                    if (show) {
                        AreYouSureDialog(
                            onDismissRequest = { show = false },
                            onConfirmed = { confirms++ },
                            text = { Text("detail") },
                        )
                    }
                }
            }
        }
        show = true
        compose.waitForIdle()
        compose.onNodeWithText("Are you sure?").assertExists()

        preferences.skipQuestAnswerConfirmations = true
        show = false
        compose.waitForIdle()
        confirms = 0
        show = true
        compose.waitForIdle()
        compose.onNodeWithText("Are you sure?").assertDoesNotExist()
        assertEquals(1, confirms)
    }

    @Test fun `unrelated confirmation dialog unchanged when skip enabled`() {
        preferences.skipQuestAnswerConfirmations = true
        var confirms = 0
        compose.setContent {
            MaterialTheme {
                ConfirmationDialog(
                    onDismissRequest = {},
                    onConfirmed = { confirms++ },
                    title = { Text("Delete cache") },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Delete cache").assertExists()
        assertEquals(0, confirms)
    }
}