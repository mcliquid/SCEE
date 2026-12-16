package de.westnordost.streetcomplete.quests.charge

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
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.pGeom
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
class AddChargeFormConfirmationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val preferences = inMemoryPrefs()
    private val actions = mutableListOf<QuestAction<ChargeAnswer>>()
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
        val element = node(tags = mapOf("amenity" to "parking", "access" to "yes", "fee" to "yes"))
        val quest = AddParkingCharge()
        actions.clear()
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                MaterialTheme {
                    CompositionLocalProvider(
                        LocalQuestType provides quest,
                        LocalElement provides element,
                        LocalPersistentQuestFormCloseButton provides true,
                    ) {
                        quest.Form(
                            on = { actions += it },
                            element = element,
                            geometry = pGeom(),
                            countryInfo = CountryInfo(
                                "DE",
                                listOf(IncompleteCountryInfo(officialLanguages = listOf("de"))),
                            ),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun `no fee answer skips generic confirmation when enabled`() {
        preferences.skipQuestAnswerConfirmations = true
        show()
        compose.onNodeWithText("Uh\u2026").performClick()
        compose.onNodeWithText("There is no fee at all").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Are you sure?").assertDoesNotExist()
        assertEquals(1, actions.size)
        assertIs<Answer<ChargeAnswer>>(actions.single())
    }
}