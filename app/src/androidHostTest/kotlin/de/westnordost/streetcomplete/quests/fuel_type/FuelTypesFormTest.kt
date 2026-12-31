package de.westnordost.streetcomplete.quests.fuel_type

import android.app.Application
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.osmquests.Action
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.quests.fuel_type.FuelType.*
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.ui.common.quest.LocalElement
import de.westnordost.streetcomplete.ui.common.quest.LocalPinQuestAnswerBarOutsideScroll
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
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS-w400dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FuelTypesFormTest {
    @get:Rule val compose = createComposeRule()

    private val preferences = inMemoryPrefs()
    private val actions = mutableListOf<QuestAction<Set<FuelType>>>()
    private val testKoin = koinApplication {
        modules(module {
            single<Preferences> { preferences }
            single<MapDataWithEditsSource> { mock { every { getWaysForNode(any()) } returns emptyList() } }
            single { FeatureDictionary.create(SystemFileSystem, "src/commonMain/composeResources/files/osmfeatures/default") }
        })
    }

    private var element: Element by mutableStateOf(node(1, tags = mapOf("amenity" to "fuel")))

    @After fun closeKoin() { testKoin.close() }

    @Composable private fun Content() {
        KoinIsolatedContext(testKoin) {
            MaterialTheme {
                // like on the main screen, each opened form has its own saved state
                rememberSaveableStateHolder().SaveableStateProvider(element.id) {
                    val quest = AddFuelTypes()
                    CompositionLocalProvider(
                        LocalQuestType provides quest,
                        LocalElement provides element,
                        LocalPinQuestAnswerBarOutsideScroll provides false,
                    ) {
                        quest.Form({ actions += it }, element, pGeom(), CountryInfo("DE", emptyList()))
                    }
                }
            }
        }
    }

    private fun show() {
        Prefs.preferences = preferences
        compose.setContent { Content() }
    }

    private fun toggle(text: String) { compose.onNodeWithText(text).performScrollTo().performClick() }

    /** the button that expands the hint is toggleable, too */
    private fun options() =
        compose.onAllNodes(isToggleable() and !hasContentDescription("More information"))

    private fun ok() = compose.onNodeWithContentDescription("OK")

    @Test fun `starts with nothing selected and cannot be confirmed`() {
        show()
        compose.onNodeWithText("Which fuels are available at this gas station?").assertExists()
        options().assertCountEquals(FuelType.entries.size)
        options().filter(isOn()).assertCountEquals(0)
        ok().assertDoesNotExist()
        compose.onNodeWithContentDescription("More information").performClick()
        compose.onNodeWithText("Select all fuels that you can identify with certainty.").assertExists()
    }

    @Test fun `can only be confirmed while something is selected`() {
        show()
        toggle("Diesel")
        ok().assertExists()
        toggle("Diesel")
        compose.waitForIdle()
        ok().assertDoesNotExist()
        assertEquals(emptyList(), actions)
    }

    @Test fun `answers with exactly the selected products`() {
        show()
        toggle("Super E10 (95)")
        toggle("Diesel")
        toggle("LPG (“Autogas”)")
        toggle("Diesel")
        assertEquals(emptyList(), actions)
        ok().performClick()
        assertEquals(setOf(SUPER_95_E10, LPG), (actions.single() as Answer).value)
    }

    @Test fun `generic super is explained and can be combined with other petrol`() {
        show()
        // same row, i.e. the explanation is also read by screen readers and can be tapped
        toggle("If no E5 or E10 label can be identified.")
        compose.onNodeWithText("Super (95)").assertIsOn()
        compose.onNodeWithText("Super E5 (95)").assertIsOff()
        toggle("Super E10 (95)")
        ok().performClick()
        assertEquals(setOf(SUPER_95_UNKNOWN_ETHANOL, SUPER_95_E10), (actions.single() as Answer).value)
    }

    @Test fun `every option answers with its own product`() {
        show()
        for (i in FuelType.entries.indices) {
            options()[i].performScrollTo().performClick()
            ok().performClick()
            assertEquals(setOf(FuelType.entries[i]), (actions.last() as Answer).value)
            options()[i].performClick()
        }
    }

    @Test fun `selection survives state restoration`() {
        Prefs.preferences = preferences
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Content() }
        toggle("Super Plus (98)")
        toggle("AdBlue from a pump (not in canisters)")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Super Plus (98)").assertIsOn()
        compose.onNodeWithText("Diesel").assertIsOff()
        ok().performClick()
        assertEquals(setOf(SUPER_PLUS_98, ADBLUE), (actions.single() as Answer).value)
    }

    @Test fun `selection does not leak to another station`() {
        show()
        toggle("Diesel")
        element = node(2, tags = mapOf("amenity" to "fuel"))
        compose.waitForIdle()
        options().filter(isOn()).assertCountEquals(0)
        ok().assertDoesNotExist()
    }

    @Test fun `cannot say does not answer`() {
        show()
        toggle("Diesel")
        compose.onNodeWithText("Uh…").performScrollTo().performClick()
        compose.onNodeWithText("Can’t say…").performClick()
        assertEquals(listOf<QuestAction<Set<FuelType>>>(Action.CantSay), actions)
    }
}
