package de.westnordost.streetcomplete.screens.main

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.russhwolf.settings.ObservableSettings
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.meta.CountryInfos
import de.westnordost.streetcomplete.data.meta.IncompleteCountryInfo
import de.westnordost.streetcomplete.data.osm.edits.ElementEditAction
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.edits.update_tags.UpdateElementTagsAction
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osm.osmquests.OsmElementQuestType
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuestController
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.quest.QuestTypeRegistry
import de.westnordost.streetcomplete.data.upload.DiscardedEdits
import de.westnordost.streetcomplete.data.visiblequests.VisibleEditTypeSource
import de.westnordost.streetcomplete.data.overlays.Edit
import de.westnordost.streetcomplete.data.overlays.OverlayAction
import de.westnordost.streetcomplete.overlays.street_parking.ParkingLotOverlayForm
import de.westnordost.streetcomplete.quests.air_pump.AddAirCompressor
import de.westnordost.streetcomplete.quests.fuel_type.AddFuelTypes
import de.westnordost.streetcomplete.screens.main.bottom_sheet.quest.OsmQuestFormContainer
import de.westnordost.streetcomplete.screens.main.errors.DiscardedEditsEffect
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.ui.theme.AppTheme
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundaries
import de.westnordost.streetcomplete.util.platform.PlatformToaster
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
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What the user is told if an edit is not applied, and what is edited in parking lots */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS-w400dp-h1600dp")
class EditFeedbackTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val preferences = inMemoryPrefs()
    private val toasts = mutableListOf<String>()
    private val edits = mutableListOf<ElementEditAction>()
    private var dismissed = 0
    private val boundaries = mock<CountryBoundaries> {
        every { isInAny(any(), any()) } returns true
        every { getIds(any()) } returns listOf("DE")
    }
    private val mapData = mock<MapDataWithEditsSource> { every { getWaysForNode(any()) } returns emptyList() }
    private val testKoin = koinApplication {
        modules(module {
            single<PlatformToaster> { object : PlatformToaster {
                override val canShowOverDialogs = true
                override fun show(text: String) { toasts += text }
            } }
            single<Preferences> { preferences }
            single<MapDataWithEditsSource> { mapData }
            single { FeatureDictionary.create(SystemFileSystem, "src/commonMain/composeResources/files/osmfeatures/default") }
            single<CountryBoundaries> { boundaries }
            single<CountryBoundaries>(named("NsiRegionBoundaries")) { boundaries }
            single { CountryInfos { IncompleteCountryInfo(officialLanguages = listOf("de")) } }
        })
    }

    @Before fun setUp() { Prefs.preferences = preferences }
    @After fun closeKoin() { testKoin.close() }

    private fun answerFuelTypes(vararg tags: Pair<String, String>) {
        val station = node(1, tags = mapOf("amenity" to "fuel", *tags))
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                AppTheme(darkTheme = false) {
                    OsmQuestFormContainer(
                        onDismiss = { dismissed++ },
                        onEdit = { action, _, _ -> edits.add(action) },
                        onLeaveNote = { _, _, _ -> },
                        onHideQuest = {},
                        onDisableQuest = {},
                        questType = AddFuelTypes(),
                        element = station,
                        geometry = pGeom(),
                        mapPosition = station.position,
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
        compose.onNodeWithText("Diesel").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("OK").performClick()
        compose.waitForIdle()
    }

    @Test fun `answer that does not change anything is reported`() {
        answerFuelTypes("fuel:diesel" to "yes")
        assertEquals(0, edits.size)
        assertEquals(1, dismissed)
        assertTrue(toasts.single().startsWith("Your answer was not saved"))
    }

    @Test fun `answer that is applied is not reported`() {
        answerFuelTypes()
        assertEquals(1, edits.size)
        assertEquals(emptyList(), toasts)
    }

    @Test fun `discarded edits are shown once and together`() {
        val discarded = DiscardedEdits()
        compose.setContent { KoinIsolatedContext(testKoin) { AppTheme(darkTheme = false) { DiscardedEditsEffect(discarded) } } }
        val message = hasText("could not be applied", substring = true)
        compose.onNode(message).assertDoesNotExist()

        compose.mainClock.autoAdvance = false
        repeat(3) { discarded.onDiscarded("AddFuelTypes", LatLon(0.0, 0.0)) }
        discarded.onFinished()
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText("3 of your changes", substring = true).assertExists()

        compose.mainClock.autoAdvance = true
        compose.waitUntil(10_000) { discarded.count.value == 0 }
        compose.waitForIdle()
        compose.onNode(message).assertDoesNotExist()
        discarded.onFinished()
        compose.waitForIdle()
        compose.onNode(message).assertDoesNotExist()
    }

    /** any quest for which "yes" confirms the current value */
    private class ParkingQuest(quest: AddAirCompressor = AddAirCompressor()) : OsmElementQuestType<Boolean> by quest {
        override val name = "AddParkingType"
    }

    @Test fun `value confirmed in the parking overlay is protected until upload`() {
        val tags = mapOf("amenity" to "fuel", "compressed_air" to "yes", "check_date:compressed_air" to "2005-01-01")
        val actions = mutableListOf<OverlayAction>()
        val registry = QuestTypeRegistry({ listOf(0 to ParkingQuest()) })
        val controller = OsmQuestController(
            mock(), mapData, mock(), registry, lazyOf(boundaries), preferences.prefs as ObservableSettings
        )
        val visible = mock<VisibleEditTypeSource> { every { isVisible(any()) } returns true }
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                AppTheme(darkTheme = false) {
                    ParkingLotOverlayForm(
                        on = { actions += it },
                        element = node(1, tags = tags, timestamp = 0),
                        geometry = pGeom(),
                        countryInfo = CountryInfo("DE", listOf(IncompleteCountryInfo(officialLanguages = listOf("de")))),
                        questTypeRegistry = registry,
                        visibleEditTypeSource = visible,
                        osmQuestController = controller,
                    )
                }
            }
        }
        val quest = hasContentDescription("Is there an air compressor", substring = true)
        compose.waitUntilAtLeastOneExists(quest, 10_000)
        compose.onNode(quest).performClick()
        compose.onNodeWithText("Yes").performClick()
        compose.waitForIdle()
        val changes = assertIs<UpdateElementTagsAction>(assertIs<Edit>(actions.single()).value).changes
        assertTrue(changes.hasConflictsTo(tags + ("compressed_air" to "no")))
    }
}
