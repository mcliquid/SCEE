package de.westnordost.streetcomplete.quests.cycleway

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.meta.IncompleteCountryInfo
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.visiblequests.QuestsHiddenController
import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.cycleway.CyclewayAndDirection
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.ui.common.quest.LocalElement
import de.westnordost.streetcomplete.ui.common.quest.LocalMapRotation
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
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS")
class AddCyclewayFormAmbiguityTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val preferences = inMemoryPrefs()
    private val testKoin = koinApplication {
        modules(module {
            single<Preferences> { preferences }
            single<MapDataWithEditsSource> {
                mock<MapDataWithEditsSource> { every { getWaysForNode(any()) } returns emptyList() }
            }
            single {
                FeatureDictionary.create(
                    SystemFileSystem,
                    "src/commonMain/composeResources/files/osmfeatures/default",
                )
            }
            single<QuestsHiddenController> { mock() }
        })
    }

    @After fun closeKoin() = testKoin.close()

    private val countryInfo = CountryInfo(
        "DE",
        listOf(
            IncompleteCountryInfo(
                isLeftHandTraffic = false,
                hasAdvisoryCycleLane = true,
                noEntrySignStyle = "default",
                centerLineStyle = "white",
                edgeLineStyle = "white",
                advisoryCycleLaneStyle = "white dashes",
                exclusiveCycleLaneStyle = "white",
                pictogramCycleLaneStyle = "white",
            ),
        ),
    )

    private fun show(
        tags: Map<String, String>,
        clickYes: Boolean = false,
        skipConfirmations: Boolean = false,
    ): List<QuestAction<Sides<CyclewayAndDirection>>> {
        Prefs.preferences = preferences
        if (skipConfirmations) preferences.putBoolean("skip_quest_answer_confirmations", true)
        val answers = mutableListOf<QuestAction<Sides<CyclewayAndDirection>>>()
        val element = way(tags = tags + ("highway" to "residential"))
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                MaterialTheme {
                    CompositionLocalProvider(
                        LocalQuestType provides AddCycleway { countryInfo },
                        LocalElement provides element,
                    ) {
                        AddCyclewayForm(
                            on = { answers.add(it) },
                            element = element,
                            geometry = pGeom(),
                            countryInfo = countryInfo,
                            preferences = preferences,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        if (clickYes) {
            compose.onNodeWithText("Yes").performClick()
            compose.waitForIdle()
        }
        return answers
    }

    @Test fun `ambiguous direction hint is visible in quest form`() {
        show(mapOf("cycleway" to "track", "cycleway:oneway" to "yes"))
        compose.onNodeWithText("ambiguous", substring = true).assertIsDisplayed()
    }

    @Test fun `ambiguous hint sits above clipped cycleway illustration at vertical road angle`() {
        Prefs.preferences = preferences
        val element = way(tags = mapOf("highway" to "residential", "cycleway" to "track", "cycleway:oneway" to "yes"))
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                MaterialTheme {
                    CompositionLocalProvider(
                        LocalQuestType provides AddCycleway { countryInfo },
                        LocalElement provides element,
                        LocalMapRotation provides 0f,
                    ) {
                        AddCyclewayForm(
                            on = {},
                            element = element,
                            geometry = pGeom(),
                            countryInfo = countryInfo,
                            preferences = preferences,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val hint = compose.onNodeWithText("ambiguous", substring = true).fetchSemanticsNode()
        val form = compose.onNodeWithTag("cycleway_street_side_form").fetchSemanticsNode()
        assertTrue(hint.boundsInRoot.bottom <= form.boundsInRoot.top + 2f)
    }

    @Test fun `bare oneway no with two tracks requires full form not blind resurvey`() {
        show(tags = mapOf("cycleway:both" to "track", "cycleway:oneway" to "no"))
        compose.onNodeWithText("Yes", ignoreCase = true).assertDoesNotExist()
        compose.onNodeWithText("ambiguous", substring = true).assertIsDisplayed()
    }

    @Test fun `unambiguous track allows resurvey yes`() {
        val answers = show(
            tags = mapOf("cycleway" to "track", "cycleway:surface" to "asphalt"),
            clickYes = true,
        )
        assertEquals(1, answers.size)
    }
}