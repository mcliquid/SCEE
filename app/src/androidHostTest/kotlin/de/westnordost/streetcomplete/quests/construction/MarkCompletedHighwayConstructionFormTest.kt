package de.westnordost.streetcomplete.quests.construction

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.osmquests.Action
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.OsmElementQuestType
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.performQuestFormFooterClick
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.ui.common.bottom_sheet.LocalPersistentQuestFormCloseButton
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
import org.xml.sax.InputSource
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import de.westnordost.streetcomplete.osm.toCheckDateString

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS")
class MarkCompletedHighwayConstructionFormTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val preferences = inMemoryPrefs()
    private val actions = mutableListOf<QuestAction<CompletedConstructionAnswer>>()
    private val testKoin = koinApplication {
        modules(module {
            single<Preferences> { preferences }
            single<MapDataWithEditsSource> { mock() }
            single {
                FeatureDictionary.create(
                    SystemFileSystem,
                    "src/commonMain/composeResources/files/osmfeatures/default",
                )
            }
        })
    }
    @After fun closeKoin() { testKoin.close() }

    private val answers get() = actions.filterIsInstance<Answer<CompletedConstructionAnswer>>().map { it.value }

    private fun show(
        tags: Map<String, String>,
        quest: OsmElementQuestType<CompletedConstructionAnswer> = MarkCompletedHighwayConstruction(),
    ) {
        Prefs.preferences = preferences
        val element = way(nodes = listOf(1, 2, 3), tags = tags)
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
                            countryInfo = CountryInfo(null, emptyList()),
                        )
                    }
                }
            }
        }
    }

    private fun row(key: String) = compose.onNode(hasText(key) and isToggleable())

    private fun toggle(key: String) = row(key).performScrollTo().performClick()

    private fun clickYes() = compose.onNodeWithText("Yes").performQuestFormFooterClick()

    private fun clickOk() = compose.onNodeWithContentDescription("OK").performClick()

    private fun clickUh() = compose.onNodeWithText("Uh\u2026").performQuestFormFooterClick()

    private fun pressBack() {
        compose.runOnIdle {
            compose.activity.onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun withExpertMode(block: () -> Unit) {
        preferences.expertMode = true
        try {
            block()
        } finally {
            preferences.expertMode = false
        }
    }

    private val reviewTitle = "Which of the existing access restrictions still apply?"
    private val finishAtDateLabel = "Will be finished at date\u2026"

    private val busRoad = mapOf(
        "highway" to "construction", "construction" to "service",
        "access" to "no", "psv" to "designated", "oneway" to "yes",
    )

    private val osmWay851787155 = mapOf(
        "access" to "no",
        "bicycle" to "yes",
        "construction" to "residential",
        "foot" to "yes",
        "highway" to "construction",
        "motor_vehicle" to "no",
        "name" to "Kaiserstraße",
        "old_ref" to "B 32",
        "smoothness" to "intermediate",
        "surface" to "asphalt",
        "temporary:access" to "no @ (2026 Apr 01 - 2027 Apr 01)",
    )

    @Test fun `completed without access tags answers immediately without second step`() {
        show(mapOf("highway" to "construction", "construction" to "cycleway"))
        clickYes()
        assertEquals(listOf<CompletedConstructionAnswer>(ConstructionState(true)), answers)
        compose.onAllNodesWithText(reviewTitle).assertCountEquals(0)
    }

    @Test fun `not completed with access tags answers immediately without second step`() {
        show(busRoad)
        compose.onNodeWithText("No").performClick()
        assertEquals(listOf<CompletedConstructionAnswer>(ConstructionState(false)), answers)
        compose.onAllNodesWithText(reviewTitle).assertCountEquals(0)
    }

    @Test fun `completed with access tags shows review with all access tags checked and no answer yet`() {
        show(busRoad)
        clickYes()
        assertTrue(actions.isEmpty())
        compose.onNodeWithText(reviewTitle).assertIsDisplayed()
        compose.onNodeWithText("Keep the access tags that still apply after construction has finished.").assertExists()
        row("access").assertIsOn()
        row("no").assertIsOn()
        row("psv").assertIsOn()
        row("designated").assertIsOn()
        // not an access tag
        compose.onAllNodesWithText("oneway").assertCountEquals(0)
    }

    @Test fun `confirm with all checked keeps all access tags`() {
        show(busRoad)
        clickYes()
        clickOk()
        assertEquals(listOf<CompletedConstructionAnswer>(ConstructionState(true, emptyMap())), answers)
    }

    @Test fun `checkboxes toggle independently and only deselected tags are removed`() {
        show(mapOf(
            "highway" to "construction", "construction" to "residential", "access" to "no",
            "motor_vehicle" to "destination", "bicycle" to "yes", "foot" to "yes",
        ))
        clickYes()
        toggle("access")
        row("access").assertIsOff()
        row("motor_vehicle").assertIsOn()
        row("bicycle").assertIsOn()
        row("foot").assertIsOn()
        // toggling back and forth
        toggle("foot")
        row("foot").assertIsOff()
        toggle("foot")
        row("foot").assertIsOn()
        clickOk()
        assertEquals(listOf<CompletedConstructionAnswer>(ConstructionState(true, mapOf("access" to "no"))), answers)
    }

    @Test fun `confirm with all unchecked removes all access tags`() {
        show(busRoad + ("motor_vehicle:conditional" to "no @ (Mo-Fr 08:00-17:00)"))
        clickYes()
        toggle("access")
        toggle("motor_vehicle:conditional")
        toggle("psv")
        clickOk()
        assertEquals(
            listOf<CompletedConstructionAnswer>(ConstructionState(true, mapOf(
                "access" to "no",
                "motor_vehicle:conditional" to "no @ (Mo-Fr 08:00-17:00)",
                "psv" to "designated",
            ))),
            answers
        )
    }

    @Test fun `answer of the review is applied as one change set`() {
        show(busRoad)
        clickYes()
        toggle("access")
        clickOk()
        val builder = StringMapChangesBuilder(busRoad)
        MarkCompletedHighwayConstruction().applyAnswerTo(answers.single(), builder, pGeom(), 0)
        val result = busRoad.toMutableMap().also { builder.create().applyTo(it) }
        assertEquals(mapOf("highway" to "service", "psv" to "designated", "oneway" to "yes"), result)
    }

    @Test fun `confirming twice only answers once`() {
        show(busRoad)
        clickYes()
        clickOk()
        clickOk()
        assertEquals(1, answers.size)
    }

    @Test fun `cancelling the review does not answer`() {
        show(busRoad)
        clickYes()
        toggle("access")
        compose.onNodeWithContentDescription("Cancel").performClick()
        // explicit confirmation is required before the input is discarded
        assertTrue(actions.isEmpty())
        compose.onNodeWithText("Discard").performClick()
        assertEquals(listOf<QuestAction<CompletedConstructionAnswer>>(Action.Dismiss), actions)
    }

    @Test fun `minor construction with access tags shows review too`() {
        show(mapOf("highway" to "residential", "construction" to "minor", "access" to "destination"))
        clickYes()
        assertTrue(actions.isEmpty())
        row("access").assertIsOn()
        clickOk()
        assertEquals(listOf<CompletedConstructionAnswer>(ConstructionState(true)), answers)
    }

    @Test fun `building construction form is unchanged and answers immediately`() {
        show(
            mapOf("building" to "construction", "construction" to "house", "access" to "private"),
            MarkCompletedBuildingConstruction()
        )
        clickYes()
        assertEquals(listOf<CompletedConstructionAnswer>(ConstructionState(true)), answers)
        compose.onAllNodesWithText(reviewTitle).assertCountEquals(0)
    }

    @Test fun `opening date with access tags skips review and keeps access`() {
        show(busRoad)
        clickUh()
        compose.onNodeWithText(finishAtDateLabel).performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onAllNodesWithText(reviewTitle).assertCountEquals(0)
        assertEquals(1, answers.size)
        val openingDate = assertIs<OpeningDate>(answers.single())
        val builder = StringMapChangesBuilder(busRoad)
        MarkCompletedHighwayConstruction().applyAnswerTo(openingDate, builder, pGeom(), 0)
        val result = busRoad.toMutableMap().also { builder.create().applyTo(it) }
        assertEquals("no", result["access"])
        assertEquals("designated", result["psv"])
        assertEquals(openingDate.date.toCheckDateString(), result["opening_date"])
    }

    @Test fun `back from access review returns to construction form without answer`() {
        show(busRoad)
        clickYes()
        toggle("access")
        row("access").assertIsOff()
        pressBack()
        compose.onNodeWithText("Yes").assertIsDisplayed()
        compose.onAllNodesWithText(reviewTitle).assertCountEquals(0)
        assertTrue(actions.isEmpty())
    }

    @Test fun `re-entering access review resets all checkboxes to checked`() {
        show(busRoad)
        clickYes()
        toggle("access")
        row("access").assertIsOff()
        pressBack()
        clickYes()
        row("access").assertIsOn()
        row("psv").assertIsOn()
    }

    @Test fun `expert mode offers manage access and edit tags on construction step`() {
        withExpertMode {
            show(mapOf("highway" to "residential", "construction" to "minor", "access" to "no"))
            clickUh()
            compose.onNodeWithText("Show/edit tags").assertExists()
            compose.onNodeWithText("Manage access\u2026").assertExists()
        }
    }

    @Test fun `expert mode hides manage access and edit tags during access review`() {
        withExpertMode {
            show(mapOf("highway" to "residential", "construction" to "minor", "access" to "no"))
            clickYes()
            compose.onNodeWithText("Show/edit tags").assertDoesNotExist()
            compose.onNodeWithText("Manage access\u2026").assertDoesNotExist()
        }
    }

    @Test fun `osm way 851787155 shows five access checkboxes all checked`() {
        show(osmWay851787155)
        clickYes()
        assertTrue(actions.isEmpty())
        for (key in listOf("access", "bicycle", "foot", "motor_vehicle", "temporary:access")) {
            row(key).assertIsOn()
        }
        compose.onNodeWithText("no @ (2026 Apr 01 - 2027 Apr 01)").assertExists()
    }

    @Test fun `temporary and conditional access values are shown in full`() {
        val accessConditional = "destination @ (Mo-Fr 08:00-17:00; except buses with residents permit AB-12345)"
        val temporaryAccess = "no @ (2026 Apr 01 - 2027 Apr 01; school holidays off)"
        show(mapOf(
            "highway" to "construction",
            "construction" to "residential",
            "access:conditional" to accessConditional,
            "temporary:access" to temporaryAccess,
        ))
        clickYes()
        row("access:conditional").assertIsOn()
        row("temporary:access").assertIsOn()
        compose.onNodeWithText(accessConditional).assertExists()
        compose.onNodeWithText(temporaryAccess).assertExists()
        row("temporary:access").performScrollTo()
        clickOk()
        assertEquals(listOf<CompletedConstructionAnswer>(ConstructionState(true, emptyMap())), answers)
    }

    @Test fun `long access list scrolls and ok confirms review`() {
        val longConditional = "destination @ (Mo-Fr 08:00-17:00; PH off; weight>7.5t; except buses and residents with permit)"
        val tags = mapOf(
            "highway" to "construction",
            "construction" to "tertiary",
            "access" to "no",
            "access:conditional" to longConditional,
            "motor_vehicle:conditional" to "$longConditional; motor override",
            "motor_vehicle:forward:conditional" to "$longConditional; forward only",
            "motor_vehicle:backward:conditional" to "$longConditional; backward only",
            "bicycle:conditional" to longConditional,
            "foot:conditional" to longConditional,
            "psv:conditional" to longConditional,
            "bus:conditional" to longConditional,
            "hgv:conditional" to longConditional,
            "taxi:conditional" to longConditional,
            "vehicle:conditional" to longConditional,
        )
        show(tags)
        clickYes()
        row("taxi:conditional").performScrollTo().performClick()
        row("taxi:conditional").assertIsOff()
        clickOk()
        assertEquals(1, answers.size)
        assertEquals(
            ConstructionState(true, mapOf("taxi:conditional" to longConditional)),
            answers.single(),
        )
    }

    @Test fun `German resources contain the review texts`() {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(
            InputSource(File("src/commonMain/composeResources/values-de/strings_ee.xml").reader(Charsets.UTF_8)))
        val nodes = doc.getElementsByTagName("string")
        val strings = (0 until nodes.length).map { nodes.item(it) }
            .associate { it.attributes.getNamedItem("name").nodeValue to it.textContent }
        assertEquals(
            "Welche der vorhandenen Zugangsbeschränkungen gelten weiterhin?",
            strings["quest_construction_access_review_title"]
        )
        assertEquals(
            "Wähle die Zugangsbeschränkungen aus, die auch nach Abschluss der Bauarbeiten weiterhin gelten.",
            strings["quest_construction_access_review_hint"]
        )
    }
}
