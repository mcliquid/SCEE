package de.westnordost.streetcomplete.quests.max_weight

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.meta.IncompleteCountryInfo
import de.westnordost.streetcomplete.data.meta.WeightMeasurementUnit
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.quests.answerApplied
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.ui.common.bottom_sheet.LocalPersistentQuestFormCloseButton
import de.westnordost.streetcomplete.ui.common.quest.LocalElement
import de.westnordost.streetcomplete.ui.common.quest.LocalQuestType
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.matcher.any
import dev.mokkery.mock
import kotlinx.io.files.SystemFileSystem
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
import kotlin.test.assertIs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS")
class AddMaxWeightFormConfirmationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val preferences = inMemoryPrefs()
    private val actions = mutableListOf<QuestAction<List<WeightRestriction>>>()
    private val testKoin = koinApplication {
        modules(module {
            single<Preferences> { preferences }
            single<MapDataWithEditsSource> {
                mock<MapDataWithEditsSource> {
                    every { getWaysForNode(any()) } returns emptyList()
                }
            }
            single {
                FeatureDictionary.create(
                    SystemFileSystem,
                    "src/commonMain/composeResources/files/osmfeatures/default",
                )
            }
        })
    }

    @After fun closeKoin() = testKoin.close()

  private fun show() {
        Prefs.preferences = preferences
        val element = way(nodes = listOf(1, 2))
        val quest = AddMaxWeight()
        actions.clear()
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                MaterialTheme {
                    CompositionLocalProvider(
                        LocalQuestType provides quest,
                        LocalElement provides element,
                        LocalPersistentQuestFormCloseButton provides true,
                    ) {
                        AddMaxWeightForm(
                            on = { actions += it },
                            countryInfo = CountryInfo(
                                "DE",
                                listOf(
                                    IncompleteCountryInfo(
                                        weightLimitUnits = listOf(WeightMeasurementUnit.METRIC_TON),
                                        officialLanguages = listOf("de"),
                                    ),
                                ),
                            ),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

  private fun clickNoSign() {
        compose.onNodeWithText("Uh\u2026").performClick()
        compose.onNodeWithText("There is no sign").performClick()
    }

    @Test fun `no sign shows confirmation by default`() {
        preferences.skipQuestAnswerConfirmations = false
        show()
        clickNoSign()
        compose.waitForIdle()
        compose.onNodeWithText("Are you sure?").assertExists()
        assertEquals(0, actions.size)
    }

    @Test fun `no sign applies empty answer once when confirmed`() {
        preferences.skipQuestAnswerConfirmations = false
        show()
        clickNoSign()
        compose.onNodeWithText("Yes, I am sure").performClick()
        compose.waitForIdle()
        assertEquals(1, actions.size)
        val answer = assertIs<Answer<List<WeightRestriction>>>(actions.single())
        assertEquals(emptyList(), answer.value)
    }

    @Test fun `no sign skips confirmation and applies same tags path when enabled`() {
        preferences.skipQuestAnswerConfirmations = true
        show()
        clickNoSign()
        compose.waitForIdle()
        compose.onNodeWithText("Are you sure?").assertDoesNotExist()
        assertEquals(1, actions.size)
        val answer = assertIs<Answer<List<WeightRestriction>>>(actions.single())
        assertEquals(emptyList(), answer.value)
    }

    @Test fun `no sign answer value matches confirmed flow tag mapping`() {
        val quest = AddMaxWeight()
        preferences.skipQuestAnswerConfirmations = true
        show()
        clickNoSign()
        compose.waitForIdle()
        val answer = assertIs<Answer<List<WeightRestriction>>>(actions.single())
        assertEquals(emptyList(), answer.value)
        assertEquals(quest.answerApplied(emptyList()), quest.answerApplied(answer.value))
    }
}