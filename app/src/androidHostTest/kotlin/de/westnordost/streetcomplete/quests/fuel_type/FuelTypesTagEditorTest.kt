package de.westnordost.streetcomplete.quests.fuel_type

import android.app.Application
import androidx.compose.material.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import de.westnordost.streetcomplete.screens.main.bottom_sheet.EditTagsForm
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
import kotlin.test.assertTrue

/** The tag editor only reports the final tags, so an answer given in there would lose the
 *  protection against changes made in the meantime. Hence, this quest must not be offered there. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS-w400dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FuelTypesTagEditorTest {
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
                    mock(), mapData, notes,
                    QuestTypeRegistry({ listOf(0 to AddFuelTypes(), 1 to AddAirCompressor()) }),
                    lazyOf(boundaries), preferences.prefs as ObservableSettings
                )
            }
        })
    }

    @After fun closeKoin() { testKoin.close() }

    private fun show(vararg tags: Pair<String, String>) {
        Prefs.preferences = preferences
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                MaterialTheme {
                    EditTagsForm(
                        onConfirmed = { confirmed += it },
                        onDismiss = {},
                        originalElement = node(1, tags = mapOf("amenity" to "fuel", *tags)),
                    )
                }
            }
        }
    }

    @Test fun `other quests can be answered in the tag editor, but not this one`() {
        show()
        compose.waitUntilAtLeastOneExists(hasContentDescription("AddAirCompressor"), 10_000)
        compose.onNodeWithContentDescription("AddFuelTypes").assertDoesNotExist()

        compose.onNodeWithContentDescription("AddAirCompressor").performClick()
        compose.onNodeWithText("Yes").performClick()
        compose.onNodeWithContentDescription("OK").performClick()
        assertTrue(StringMapEntryAdd("compressed_air", "yes") in confirmed.single().changes)
    }

    @Test fun `fuel tags can still be edited manually`() {
        show("fuel:diesel" to "yes")
        compose.onNodeWithText("yes").performTextReplacement("no")
        compose.onNodeWithContentDescription("OK").performClick()
        assertEquals(listOf(StringMapChanges(setOf(StringMapEntryModify("fuel:diesel", "yes", "no")))), confirmed)
    }
}
