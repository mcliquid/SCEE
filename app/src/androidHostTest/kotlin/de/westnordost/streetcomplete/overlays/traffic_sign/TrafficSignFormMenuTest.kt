package de.westnordost.streetcomplete.overlays.traffic_sign

import android.app.Application
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.traffic_signs.TrafficSignCatalogues
import de.westnordost.streetcomplete.osm.traffic_sign.TrafficSignTestData
import de.westnordost.streetcomplete.data.overlays.Action
import de.westnordost.streetcomplete.data.overlays.OverlayAction
import de.westnordost.streetcomplete.quests.traffic_sign.AddTrafficSignType
import de.westnordost.streetcomplete.quests.traffic_sign.TrafficSignAnswer
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.ui.common.quest.LocalElement
import de.westnordost.streetcomplete.ui.common.quest.LocalQuestType
import de.westnordost.osmfeatures.FeatureDictionary
import dev.mokkery.mock
import kotlinx.io.files.SystemFileSystem
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/** The menus at the bottom of the traffic sign quest ("Uh…") and overlay (more button) are there
 *  with the default, pinned layout, also below the tall traffic sign editor, and contain the
 *  usual actions, e.g. the tag editor */
@RunWith(RobolectricTestRunner::class)
// landscape: the sheet starts expanded, as on a device after pulling it up
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS-land")
@OptIn(ExperimentalTestApi::class)
class TrafficSignFormMenuTest {
    @get:Rule val compose = createComposeRule()
    private val preferences = inMemoryPrefs()
    private val testKoin = koinApplication {
        modules(module {
            single<Preferences> { preferences }
            single<MapDataWithEditsSource> { mock() }
            single<TrafficSignCatalogues> { TrafficSignTestData.bundledCatalogues }
            single {
                FeatureDictionary.create(SystemFileSystem, "src/commonMain/composeResources/files/osmfeatures/default")
            }
        })
    }
    private val element = way(
        nodes = listOf(1, 2, 3),
        tags = mapOf("highway" to "residential", "traffic_sign" to "DE:260,1026-36,1022-11"),
    )

    @Before fun setUp() {
        Prefs.preferences = preferences
        preferences.expertMode = true
    }
    @After fun closeKoin() { testKoin.close() }

    private fun waitForEditor() {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasContentDescription("Open these signs in the OSM Traffic Sign Tool")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun `quest has the Uh menu with tag editor and split way`() {
        val quest = AddTrafficSignType({ null })
        val actions = mutableListOf<QuestAction<TrafficSignAnswer>>()
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                MaterialTheme {
                    CompositionLocalProvider(LocalQuestType provides quest, LocalElement provides element) {
                        quest.Form(on = { actions += it }, element = element, geometry = pGeom(), countryInfo = CountryInfo(null, emptyList()))
                    }
                }
            }
        }
        waitForEditor()
        compose.onNodeWithText("Uh…").assertIsDisplayed().performClick()
        compose.onNode(hasText("Show/edit tags")).assertIsDisplayed()
        compose.onNode(hasText("Differs along the way…")).assertIsDisplayed()
    }

    @Test fun `overlay has the more menu with tag editor and split way`() {
        val actions = mutableListOf<OverlayAction>()
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                MaterialTheme {
                    CompositionLocalProvider(LocalElement provides element) {
                        TrafficSignOverlayForm(on = { actions += it }, way = element, geometry = pGeom(), country = "DE")
                    }
                }
            }
        }
        waitForEditor()
        compose.onNodeWithContentDescription("More").assertIsDisplayed().performClick()
        compose.onNode(hasText("Show/edit tags")).assertIsDisplayed()
        compose.onNode(hasText("Split way")).assertIsDisplayed()
        compose.onNode(hasText("Split way")).performClick()
        compose.waitForIdle()
        assertEquals(listOf<OverlayAction>(Action.SplitWay), actions)
        // no separate "split way" button besides the menu entry
        assertEquals(0, compose.onAllNodes(hasText("Split way")).fetchSemanticsNodes().size)
    }
}
