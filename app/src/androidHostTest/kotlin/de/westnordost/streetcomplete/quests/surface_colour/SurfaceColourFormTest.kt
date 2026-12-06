package de.westnordost.streetcomplete.quests.surface_colour

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.meta.IncompleteCountryInfo
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.OsmElementQuestType
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.osm.surface_colour.RoadCyclewaySurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.resolveCyclewaySurfaceColourTarget
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.ui.common.quest.LocalElement
import de.westnordost.streetcomplete.ui.common.quest.LocalQuestType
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
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS-w800dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class SurfaceColourFormTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val preferences = inMemoryPrefs()
    private val country = CountryInfo("DE", listOf(IncompleteCountryInfo(isLeftHandTraffic = false)))
    private val testKoin = koinApplication {
        modules(module {
            single<Preferences> { preferences }
            single<MapDataWithEditsSource> { mock() }
            single { FeatureDictionary.create(SystemFileSystem, "src/commonMain/composeResources/files/osmfeatures/default") }
        })
    }

    @After fun closeKoin() { testKoin.close() }

    private fun inputOtherSurfaceColour(value: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasTestTag(OTHER_SURFACE_COLOUR_INPUT_TAG), useUnmergedTree = true)
                .fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithTag(OTHER_SURFACE_COLOUR_INPUT_TAG, useUnmergedTree = true).performTextInput(value)
    }

    private fun show(quest: OsmElementQuestType<*>, element: Element, content: @Composable () -> Unit) {
        Prefs.preferences = preferences
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                MaterialTheme {
                    CompositionLocalProvider(LocalQuestType provides quest, LocalElement provides element) {
                        content()
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private val crossing = way(1, listOf(1, 2), mapOf(
        "highway" to "cycleway", "cycleway" to "crossing", "crossing:markings:colour" to "white",
    ))

    @Test fun `none is shown as answer and answers with explicit none`() {
        val answers = mutableListOf<SurfaceColourAnswer>()
        show(AddCyclewaySurfaceColour(), crossing) {
            AddCyclewaySurfaceColourForm(
                on = { if (it is Answer) answers += it.value },
                target = resolveCyclewaySurfaceColourTarget(crossing.tags)!!,
            )
        }
        compose.onNodeWithText("What colour is the surface of this bicycle crossing?").assertIsDisplayed()
        compose.onNodeWithText("No coloured surface marking").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(listOf(SurfaceColourAnswer("none")), answers)
    }

    @Test fun `selecting a colour answers with its osm value`() {
        val answers = mutableListOf<SurfaceColourAnswer>()
        show(AddCyclewaySurfaceColour(), crossing) {
            AddCyclewaySurfaceColourForm(
                on = { if (it is Answer) answers += it.value },
                target = resolveCyclewaySurfaceColourTarget(crossing.tags)!!,
            )
        }
        for (label in listOf("Red", "Grey", "Black")) {
            compose.onNodeWithText(label).performScrollTo().performClick()
            compose.waitForIdle()
        }
        assertEquals(listOf("red", "grey", "black").map(::SurfaceColourAnswer), answers)
    }

    @Test fun `single open side of road-attached lane answers directly`() {
        val road = way(2, listOf(1, 2), mapOf("highway" to "residential", "cycleway:right" to "lane"))
        val answers = mutableListOf<RoadCyclewaySurfaceColourAnswer>()
        show(AddRoadAttachedCyclewaySurfaceColour(), road) {
            AddRoadAttachedCyclewaySurfaceColourForm({ if (it is Answer) answers += it.value }, road, pGeom(), country)
        }
        compose.onNodeWithText("No coloured surface marking").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(listOf(RoadCyclewaySurfaceColourAnswer(right = SurfaceColourAnswer("none"))), answers)
    }

    @Test fun `both sides with same colour`() {
        val road = way(3, listOf(1, 2), mapOf("highway" to "residential", "cycleway:both" to "lane"))
        val answers = mutableListOf<RoadCyclewaySurfaceColourAnswer>()
        show(AddRoadAttachedCyclewaySurfaceColour(), road) {
            AddRoadAttachedCyclewaySurfaceColourForm({ if (it is Answer) answers += it.value }, road, pGeom(), country)
        }
        compose.onNodeWithText("Cycle lane / track on the left").assertIsDisplayed()
        compose.onNodeWithText("Cycle lane / track on the right").assertIsDisplayed()
        compose.onNodeWithText("Both sides have the same colour").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Red").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("OK").performClick()
        compose.waitForIdle()
        val red = SurfaceColourAnswer("red")
        assertEquals(listOf(RoadCyclewaySurfaceColourAnswer(red, red)), answers)
    }

    @Test fun `road colour picker other colour opens custom dialog`() {
        val road = way(4, listOf(1, 2), mapOf("highway" to "residential", "cycleway:both" to "lane"))
        show(AddRoadAttachedCyclewaySurfaceColour(), road) {
            AddRoadAttachedCyclewaySurfaceColourForm({ }, road, pGeom(), country)
        }
        compose.onNodeWithText("Both sides have the same colour").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Other colour").onLast().performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test fun `road-attached per-side custom colours`() {
        val road = way(5, listOf(1, 2), mapOf("highway" to "residential", "cycleway:both" to "lane"))
        val answers = mutableListOf<RoadCyclewaySurfaceColourAnswer>()
        show(AddRoadAttachedCyclewaySurfaceColour(), road) {
            AddRoadAttachedCyclewaySurfaceColourForm({ if (it is Answer) answers += it.value }, road, pGeom(), country)
        }
        for ((sideLabel, value) in listOf(
            "Cycle lane / track on the left" to "beige",
            "Cycle lane / track on the right" to "#aabbcc",
        )) {
            compose.onNodeWithText(sideLabel).performScrollTo().performClick()
            compose.waitForIdle()
            compose.onAllNodesWithText("Other colour").onLast().performClick()
            compose.waitForIdle()
            inputOtherSurfaceColour(value)
            compose.onNodeWithText("OK").performClick()
            compose.waitForIdle()
        }
        compose.onNodeWithContentDescription("OK").performClick()
        compose.waitForIdle()
        assertEquals(
            listOf(
                RoadCyclewaySurfaceColourAnswer(
                    left = SurfaceColourAnswer("beige"),
                    right = SurfaceColourAnswer("#aabbcc"),
                )
            ),
            answers,
        )
    }

    @Test fun `road both-sides picker applies same custom colour`() {
        val road = way(6, listOf(1, 2), mapOf("highway" to "residential", "cycleway:both" to "lane"))
        val answers = mutableListOf<RoadCyclewaySurfaceColourAnswer>()
        show(AddRoadAttachedCyclewaySurfaceColour(), road) {
            AddRoadAttachedCyclewaySurfaceColourForm({ if (it is Answer) answers += it.value }, road, pGeom(), country)
        }
        compose.onNodeWithText("Both sides have the same colour").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Other colour").onLast().performClick()
        compose.waitForIdle()
        inputOtherSurfaceColour("#c84747")
        compose.onNodeWithText("OK").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("OK").performClick()
        compose.waitForIdle()
        val custom = SurfaceColourAnswer("#c84747")
        assertEquals(listOf(RoadCyclewaySurfaceColourAnswer(custom, custom)), answers)
    }
}