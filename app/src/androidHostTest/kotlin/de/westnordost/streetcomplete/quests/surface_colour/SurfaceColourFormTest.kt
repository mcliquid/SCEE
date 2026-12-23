package de.westnordost.streetcomplete.quests.surface_colour

import android.app.Application
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.meta.IncompleteCountryInfo
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.osmquests.Action
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.OsmElementQuestType
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuest
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuestSource
import dev.mokkery.answering.calls
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.matcher.any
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
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS-w800dp-h1600dp")
class SurfaceColourFormTest {
    @get:Rule val compose = createComposeRule()

    private val preferences = inMemoryPrefs()
    private val country = CountryInfo("DE", listOf(IncompleteCountryInfo(isLeftHandTraffic = false)))
    private val testKoin = koinApplication {
        modules(module {
            single<Preferences> { preferences }
            single<MapDataWithEditsSource> { mock() }
            single { FeatureDictionary.create(SystemFileSystem, "src/commonMain/composeResources/files/osmfeatures/default") }
        })
    }

    private var auxiliaryKoin: org.koin.core.KoinApplication? = null

    private fun withQuestSource(quests: OsmQuestSource, block: @Composable () -> Unit) {
        auxiliaryKoin?.close()
        auxiliaryKoin = koinApplication {
            modules(module {
                single<Preferences> { preferences }
                single<MapDataWithEditsSource> { mock() }
                single<OsmQuestSource> { quests }
                single { FeatureDictionary.create(SystemFileSystem, "src/commonMain/composeResources/files/osmfeatures/default") }
            })
        }
        compose.setContent {
            KoinIsolatedContext(auxiliaryKoin!!) {
                MaterialTheme { block() }
            }
        }
        compose.waitForIdle()
    }

    @After fun closeAuxiliaryKoin() {
        auxiliaryKoin?.close()
        auxiliaryKoin = null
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
        compose.onNodeWithText("What colour is the surface of this crossing?").assertIsDisplayed()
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

    @Test fun `stale plain cycleway dispatches dismiss once`() {
        val plain = way(9, listOf(1, 2), mapOf("highway" to "cycleway"))
        var dismissals = 0
        val quests = mock<OsmQuestSource> {
            every { getValidated(any()) } calls { null }
        }
        withQuestSource(quests) {
            CompositionLocalProvider(
                LocalQuestType provides AddCyclewaySurfaceColour(),
                LocalElement provides plain,
            ) {
                AddCyclewaySurfaceColourQuestForm(
                    on = { if (it == Action.Dismiss) dismissals++ },
                    element = plain,
                    geometry = pGeom(),
                )
            }
        }
        compose.waitUntil(10_000) { dismissals == 1 }
    }

    @Test fun `valid crossing opens quest form after validation`() {
        val plainCrossing = way(10, listOf(1, 2), mapOf("highway" to "cycleway", "cycleway" to "crossing"))
        val quests = mock<OsmQuestSource> {
            every { getValidated(any()) } calls { (q: OsmQuest) -> q }
        }
        withQuestSource(quests) {
            CompositionLocalProvider(
                LocalQuestType provides AddCyclewaySurfaceColour(),
                LocalElement provides plainCrossing,
            ) {
                AddCyclewaySurfaceColourQuestForm(
                    on = { },
                    element = plainCrossing,
                    geometry = pGeom(),
                )
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("What colour is the surface of this crossing?").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun `road colour picker same-both opens preset grid`() {
        val road = way(4, listOf(1, 2), mapOf("highway" to "residential", "cycleway:both" to "lane"))
        show(AddRoadAttachedCyclewaySurfaceColour(), road) {
            AddRoadAttachedCyclewaySurfaceColourForm({ }, road, pGeom(), country)
        }
        compose.onNodeWithText("Both sides have the same colour").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Red", substring = false).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Red").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("OK").assertIsDisplayed()
    }
}
