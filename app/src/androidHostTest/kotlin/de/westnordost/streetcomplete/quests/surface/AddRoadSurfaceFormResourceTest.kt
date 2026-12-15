package de.westnordost.streetcomplete.quests.surface

import android.app.Application
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.osmquests.OsmElementQuestType
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.ui.common.quest.LocalElement
import de.westnordost.streetcomplete.ui.common.quest.LocalQuestType
import dev.mokkery.mock
import kotlinx.io.files.SystemFileSystem
import org.jetbrains.compose.resources.stringResource
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AddRoadSurfaceFormResourceTest {
    @get:Rule val compose = createComposeRule()

    private val preferences = inMemoryPrefs()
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

    @After fun closeKoin() {
        testKoin.close()
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun `metal grid label resolves in English`() {
        compose.setContent { MaterialTheme { Text(stringResource(Res.string.quest_surface_value_metal_grid)) } }
        compose.onNodeWithText("Metal grid").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "de-rDE")
    fun `metal grid label resolves in German`() {
        compose.setContent { MaterialTheme { Text(stringResource(Res.string.quest_surface_value_metal_grid)) } }
        compose.onNodeWithText("Metallgitter").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun `road surface form composes with English resources`() {
        Prefs.preferences = preferences
        val element = way(tags = mapOf("highway" to "residential"))
        val quest: OsmElementQuestType<*> = AddRoadSurface()
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                MaterialTheme {
                    CompositionLocalProvider(
                        LocalQuestType provides quest,
                        LocalElement provides element,
                    ) {
                        AddRoadSurfaceForm(
                            on = {},
                            element = element,
                            geometry = pGeom(),
                            countryInfo = CountryInfo("DE", emptyList()),
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Asphalt").assertIsDisplayed()
    }
}