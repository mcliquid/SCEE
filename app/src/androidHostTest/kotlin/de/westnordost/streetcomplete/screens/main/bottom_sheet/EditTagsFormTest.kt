package de.westnordost.streetcomplete.screens.main.bottom_sheet

import android.app.Application
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.russhwolf.settings.ObservableSettings
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfos
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryAdd
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryModify
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuestController
import de.westnordost.streetcomplete.data.osmnotes.edits.NotesWithEditsSource
import de.westnordost.streetcomplete.data.preferences.OpenRouterApiKeyStore
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.quest.QuestTypeRegistry
import de.westnordost.streetcomplete.quests.air_pump.AddAirCompressor
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundaries
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.matcher.any
import dev.mokkery.mock
import kotlinx.io.files.SystemFileSystem
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS-w400dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditTagsFormTest {
    @get:Rule val compose = createComposeRule()

    private val preferences = inMemoryPrefs()
    private val confirmed = mutableListOf<StringMapChanges>()
    private val boundaries = mock<CountryBoundaries> {
        every { isInAny(any(), any()) } returns true
        every { getIds(any()) } returns listOf("DE")
    }
    private val mapData = mock<MapDataWithEditsSource> {
        every { getGeometry(any(), any()) } returns pGeom()
        every { getWaysForNode(any()) } returns emptyList()
    }
    private val notes = mock<NotesWithEditsSource> {
        every { getAllPositions(any()) } returns emptyList()
    }
    private val testKoin = koinApplication {
        modules(module {
            single<Preferences> { preferences }
            single<MapDataWithEditsSource> { mapData }
            single { FeatureDictionary.create(SystemFileSystem, "src/commonMain/composeResources/files/osmfeatures/default") }
            single { OpenRouterApiKeyStore(ApplicationProvider.getApplicationContext()) }
            single { CountryInfos(Res) }
            single<CountryBoundaries> { boundaries }
            single<CountryBoundaries>(named("NsiRegionBoundaries")) { boundaries }
            single {
                OsmQuestController(
                    mock(), mapData, notes, QuestTypeRegistry({ listOf(0 to AddAirCompressor()) }),
                    lazyOf(boundaries), preferences.prefs as ObservableSettings
                )
            }
        })
    }

    private val unsorted = linkedMapOf(
        "website" to "w", "name" to "n", "fuel:e10" to "yes", "amenity" to "fuel", "fuel:diesel" to "yes",
    )
    private val sortedKeys = listOf("amenity", "fuel:diesel", "fuel:e10", "name", "website")

    @Before fun setUp() { Prefs.preferences = preferences }
    @After fun closeKoin() { testKoin.close() }

    @Composable private fun Editor(tags: Map<String, String>, initialTags: Map<String, String> = tags) {
        KoinIsolatedContext(testKoin) {
            MaterialTheme {
                EditTagsForm(
                    onConfirmed = { confirmed += it },
                    onDismiss = {},
                    originalElement = node(1, tags = tags),
                    initialTags = initialTags,
                )
            }
        }
    }

    /** the keys in the order as displayed: each row has two text fields, key and value */
    private fun shownKeys(): List<String> =
        compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            .sortedWith(compareBy({ it.positionInRoot.y }, { it.positionInRoot.x }))
            .map { it.config[SemanticsProperties.EditableText].text }
            .filterIndexed { i, _ -> i % 2 == 0 }

    private fun field(text: String) = compose.onAllNodes(hasSetTextAction() and hasText(text)).onFirst()
    private fun addRow() {
        compose.onNodeWithContentDescription("add tag").performClick()
        compose.waitForIdle()
    }

    @Test fun `tags are sorted initially and after restoration`() {
        val tester = StateRestorationTester(compose)
        tester.setContent { Editor(unsorted) }
        assertEquals(sortedKeys, shownKeys())
        tester.emulateSavedInstanceStateRestore()
        assertEquals(sortedKeys, shownKeys())
    }

    @Test fun `rows and focus stay in place while editing, answering a quest sorts again`() {
        compose.setContent { Editor(unsorted) }

        field("name").performClick()
        field("name").performTextReplacement("zname")
        field("zname").assertIsFocused()
        assertEquals(listOf("amenity", "fuel:diesel", "fuel:e10", "zname", "website"), shownKeys())

        addRow()
        field("").performTextReplacement("brand")
        field("brand").assertIsFocused()
        assertEquals(listOf("amenity", "fuel:diesel", "fuel:e10", "zname", "website", "brand"), shownKeys())
        addRow()

        compose.waitUntilAtLeastOneExists(hasContentDescription("AddAirCompressor"), 10_000)
        compose.onNodeWithContentDescription("AddAirCompressor").performClick()
        compose.onNodeWithText("Yes").performClick()
        compose.waitForIdle()
        assertEquals(
            listOf("amenity", "brand", "check_date:compressed_air", "compressed_air", "fuel:diesel", "fuel:e10", "website", "zname", ""),
            shownKeys()
        )
    }

    @Test fun `traffic sign tags can still be edited manually`() {
        compose.setContent { Editor(mapOf("highway" to "path", "traffic_sign" to "DE:240")) }
        field("DE:240").performTextReplacement("DE:241")
        addRow()
        field("").performTextReplacement("traffic_sign:forward")
        field("").performTextReplacement("DE:250")
        compose.onNodeWithContentDescription("OK").performClick()
        assertEquals(
            StringMapChanges(setOf(
                StringMapEntryModify("traffic_sign", "DE:240", "DE:241"),
                StringMapEntryAdd("traffic_sign:forward", "DE:250"),
            )),
            confirmed.single()
        )
    }

    //region keys that are only the same after trimming

    private fun shownErrors(): List<String> =
        compose.onAllNodes(hasSetTextAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
            .fetchSemanticsNodes().map { it.config[SemanticsProperties.EditableText].text }.sorted()

    private val ok get() = compose.onNodeWithContentDescription("OK")

    @Test fun `keys differing in leading whitespace block confirmation until one is renamed`() {
        // operator is a change of its own, so OK would be shown without the collision
        compose.setContent { Editor(mapOf("name" to "A"), mapOf("name" to "A", " name" to "B", "operator" to "C")) }
        ok.assertDoesNotExist()
        assertEquals(listOf(" name", "name"), shownErrors())
        assertEquals(listOf(" name", "name", "operator"), shownKeys())
        field("A").assertExists()
        field("B").assertExists()

        field(" name").performTextReplacement(" name:en")
        assertEquals(emptyList(), shownErrors())
        ok.performClick()
        assertEquals(
            StringMapChanges(setOf(StringMapEntryAdd("name:en", "B"), StringMapEntryAdd("operator", "C"))),
            confirmed.single()
        )
    }

    @Test fun `typed key with trailing whitespace blocks confirmation, also after restoration, until deleted`() {
        val tester = StateRestorationTester(compose)
        tester.setContent { Editor(mapOf("name" to "A", "amenity" to "cafe")) }
        addRow()
        field("").performTextReplacement("name ")
        field("").performTextReplacement("B")
        ok.assertDoesNotExist()

        tester.emulateSavedInstanceStateRestore()
        ok.assertDoesNotExist()
        assertEquals(listOf("amenity", "name", "name "), shownKeys())
        assertEquals(listOf("name", "name "), shownErrors())
        field("B").assertExists()

        // the user keeps the new value and deletes the old row: first click clears, second removes
        repeat(2) { compose.onAllNodes(hasContentDescription("Delete"))[1].performClick() }
        assertEquals(listOf("amenity", "name "), shownKeys())
        ok.performClick()
        assertEquals(StringMapChanges(setOf(StringMapEntryModify("name", "A", "B"))), confirmed.single())
    }

    @Test fun `confirmation stays blocked until the last of several same keys is resolved`() {
        compose.setContent {
            Editor(mapOf("name" to "A"), mapOf("name" to "A", " name" to "B", "name " to "C", "operator" to "D"))
        }
        ok.assertDoesNotExist()
        field(" name").performTextReplacement("name:en")
        ok.assertDoesNotExist()
        assertEquals(listOf("name", "name "), shownErrors())
        field("name ").performTextReplacement("name:de")
        ok.assertExists()
    }

    @Test fun `single key with whitespace and blank rows do not block confirmation`() {
        compose.setContent { Editor(mapOf("amenity" to "cafe"), mapOf("amenity" to "cafe", " name " to " A ", "" to "", " " to "")) }
        assertEquals(emptyList(), shownErrors())
        ok.performClick()
        assertEquals(StringMapChanges(setOf(StringMapEntryAdd("name", "A"))), confirmed.single())
    }

    //endregion
}
