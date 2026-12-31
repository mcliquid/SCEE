package de.westnordost.streetcomplete.quests.existence

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.westnordost.osmfeatures.Feature
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfos
import de.westnordost.streetcomplete.data.meta.IncompleteCountryInfo
import de.westnordost.streetcomplete.data.osm.edits.ElementEditAction
import de.westnordost.streetcomplete.data.osm.edits.ElementIdProvider
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.edits.delete.DeletePoiNodeAction
import de.westnordost.streetcomplete.data.osm.geometry.ElementPointGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.MapDataChanges
import de.westnordost.streetcomplete.data.osm.mapdata.MapDataRepository
import de.westnordost.streetcomplete.data.osm.mapdata.Node
import de.westnordost.streetcomplete.data.osm.mapdata.Relation
import de.westnordost.streetcomplete.data.osm.mapdata.Way
import de.westnordost.streetcomplete.data.osm.osmquests.OsmElementQuestType
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.quests.shop_type.CheckShopExistence
import de.westnordost.streetcomplete.screens.main.bottom_sheet.quest.OsmQuestFormContainer
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.rel
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.ui.theme.AppTheme
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundaries
import de.westnordost.streetcomplete.util.ktx.getFeature
import de.westnordost.streetcomplete.util.platform.PlatformToaster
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
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What happens to the OSM element when the user answers "no" in the real quest form */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS")
class CheckExistenceDeleteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val featureDictionary =
        FeatureDictionary.create(SystemFileSystem, "src/commonMain/composeResources/files/osmfeatures/default")
    private val getFeature: (Element) -> Feature? = { featureDictionary.getFeature(it, listOf("en", null)) }
    private val checkExistence = CheckExistence(getFeature)
    private val checkShopExistence = CheckShopExistence(getFeature)

    private val preferences = inMemoryPrefs()
    private val edits = ArrayList<ElementEditAction>()

    private val testKoin = koinApplication {
        val countryBoundaries = mock<CountryBoundaries> { every { getIds(any()) } returns listOf("DE") }
        modules(module {
            single<Preferences> { preferences }
            single<PlatformToaster> { mock() }
            single<MapDataWithEditsSource> { mock<MapDataWithEditsSource>().also {
                every { it.getWaysForNode(any()) } returns emptyList()
            } }
            single { featureDictionary }
            single<CountryBoundaries> { countryBoundaries }
            single<CountryBoundaries>(named("NsiRegionBoundaries")) { countryBoundaries }
            single { CountryInfos { IncompleteCountryInfo(officialLanguages = listOf("de")) } }
        })
    }

    @After fun closeKoin() { testKoin.close() }

    @Test fun `answering no deletes a free-floating water tap`() {
        val tap = oldNode("man_made" to "water_tap", "drinking_water" to "no")
        answerNoAndConfirm(tap)

        val changes = applyEdit(tap)
        assertEquals(listOf<Element>(tap), changes.deletions.toList())
        assertTrue(changes.modifications.isEmpty())
        assertTrue(changes.creations.isEmpty())
    }

    @Test fun `answering no deletes free-floating boating facilities`() {
        val dumpStation = oldNode(
            "waterway" to "sanitary_dump_station",
            "seamark:type" to "small_craft_facility",
            "seamark:small_craft_facility:category" to "pump-out",
        )
        answerNoAndConfirm(dumpStation)
        assertEquals(listOf<Element>(dumpStation), applyEdit(dumpStation).deletions.toList())
    }

    @Test fun `answering no on a water tap that is part of a way keeps the node but clears its tags`() {
        val tap = oldNode("man_made" to "water_tap")
        answerNoAndConfirm(tap)

        val changes = applyEdit(tap, ways = listOf(way()))
        assertTrue(changes.deletions.isEmpty())
        assertEquals(emptyMap(), changes.modifications.single().tags)
    }

    @Test fun `answering no on a water tap in a relation keeps the node and leaves a fixme`() {
        val tap = oldNode("man_made" to "water_tap")
        answerNoAndConfirm(tap)

        val changes = applyEdit(tap, relations = listOf(rel()))
        assertTrue(changes.deletions.isEmpty())
        assertEquals(setOf("fixme"), changes.modifications.single().tags.keys)
    }

    @Test fun `answering no does nothing until it is confirmed`() {
        val tap = oldNode("man_made" to "water_tap")
        show(checkExistence, tap)
        compose.onNodeWithText("No").performClick()
        compose.waitForIdle()
        assertTrue(edits.isEmpty())
        compose.onNodeWithText("I will check").performClick()
        compose.waitForIdle()
        assertTrue(edits.isEmpty())
    }

    // DeletePoiNodeAction does not look at the tags: such nodes must not get the quest to begin with
    @Test fun `deleting would destroy the other feature, so the quest is not asked`() {
        for (tags in listOf(
            arrayOf("man_made" to "water_tap", "office" to "government"),
            arrayOf("man_made" to "water_tap", "seamark:type" to "beacon_lateral"),
            arrayOf("waterway" to "sanitary_dump_station", "tourism" to "caravan_site"),
            arrayOf("waterway" to "water_point", "leisure" to "slipway"),
            arrayOf("waterway" to "fuel", "man_made" to "pier"),
            arrayOf("waterway" to "fuel", "historic" to "memorial"),
        )) {
            val node = oldNode(*tags)
            val delete = DeletePoiNodeAction(node).createUpdates(repository(node), ElementIdProvider(emptyList()))
            assertEquals(tags.toMap(), delete.deletions.single().tags)
            assertFalse(checkExistence.isApplicableTo(node), tags.joinToString())
        }
    }

    @Test fun `answering no on a named boat fuel station does not offer to delete it`() {
        val fuel = oldNode("waterway" to "fuel", "name" to "Bootstankstelle")
        assertFalse(checkExistence.isApplicableTo(fuel))
        assertTrue(checkShopExistence.isApplicableTo(fuel))

        show(checkShopExistence, fuel)
        compose.onNodeWithText("No").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("It does not exist").assertDoesNotExist()
        compose.onNodeWithText("What’s here now instead?").assertExists()
        assertTrue(edits.isEmpty())
    }

    private fun oldNode(vararg tags: Pair<String, String>) =
        node(tags = mapOf(*tags), timestamp = 0)

    private fun answerNoAndConfirm(node: Node) {
        assertTrue(checkExistence.isApplicableTo(node))
        show(checkExistence, node)
        compose.onNodeWithText("No").performClick()
        compose.onNodeWithText("It does not exist").performClick()
        compose.waitForIdle()
    }

    private fun applyEdit(
        node: Node,
        ways: List<Way> = emptyList(),
        relations: List<Relation> = emptyList()
    ): MapDataChanges {
        val action = assertIs<DeletePoiNodeAction>(edits.single())
        assertEquals(node, action.originalNode)
        return action.createUpdates(repository(node, ways, relations), ElementIdProvider(emptyList()))
    }

    private fun repository(
        node: Node,
        ways: List<Way> = emptyList(),
        relations: List<Relation> = emptyList()
    ) = mock<MapDataRepository> {
        every { getNode(node.id) } returns node
        every { getWaysForNode(node.id) } returns ways
        every { getRelationsForNode(node.id) } returns relations
    }

    private fun show(questType: OsmElementQuestType<*>, node: Node) {
        Prefs.preferences = preferences
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                AppTheme(darkTheme = false) {
                    OsmQuestFormContainer(
                        onDismiss = {},
                        onEdit = { action, _, _ -> edits.add(action) },
                        onLeaveNote = { _, _, _ -> },
                        onHideQuest = {},
                        onDisableQuest = {},
                        questType = questType,
                        element = node,
                        geometry = ElementPointGeometry(node.position),
                        mapPosition = node.position,
                        mapRotation = 0f,
                        mapTilt = 0f,
                        mapMetersPerDp = 1.0,
                        onSetMapMarkers = {},
                        onSetMapOverlay = {},
                        lastMapClick = null,
                    )
                }
            }
        }
    }
}
