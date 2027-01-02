package de.westnordost.streetcomplete.quests.toilets_disposal

import android.app.Application
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.quests.answerAppliedTo
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.ui.common.quest.LocalElement
import de.westnordost.streetcomplete.ui.common.quest.LocalPinQuestAnswerBarOutsideScroll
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
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE-w360dp-h640dp")
class AddToiletsDisposalFormTest {
    @get:Rule val compose = createComposeRule()

    private val preferences = inMemoryPrefs()
    private val quest = AddToiletsDisposal()
    private val element = node(tags = mapOf("amenity" to "toilets"))
    private val actions = mutableListOf<QuestAction<ToiletsDisposalType>>()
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

    @Composable
    private fun Content() {
        KoinIsolatedContext(testKoin) {
            MaterialTheme {
                CompositionLocalProvider(
                    LocalQuestType provides quest,
                    LocalElement provides element,
                    LocalPinQuestAnswerBarOutsideScroll provides false,
                ) {
                    quest.Form(
                        on = { actions += it },
                        element = element,
                        geometry = pGeom(),
                        countryInfo = CountryInfo("DE", emptyList()),
                    )
                }
            }
        }
    }

    private val flushLabel = "Das Abwasser wird mit Wasser gespült"
    private val pitLabel = "Das Abwasser wird in einer Grube gesammelt"
    private val chemicalLabel = "Das Abwasser wird in einem Chemietank gesammelt"

    @Test fun `shows all disposal options as radio list with full german labels on narrow display`() {
        actions.clear()
        showForm()
        val labels = listOf(flushLabel, pitLabel, chemicalLabel)
        val textBounds = labels.map { label ->
            compose.onNodeWithText(label, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            widestBoundsForText(label)
        }
        // Horizontal answer-bar segments on 360 dp are far narrower than radio-row labels.
        val minLabelWidthPx = 200f
        textBounds.forEach { bounds ->
            assertTrue(bounds.width >= minLabelWidthPx, "label width ${bounds.width} looks clipped")
        }
        val yCenters = textBounds.map { it.center.y }
        assertTrue(yCenters.distinct().size >= 3, "labels should stack vertically, not share one footer row")
        for (suffix in listOf("Wasser gespült", "einer Grube", "Chemietank")) {
            compose.onNodeWithText(suffix, substring = true, useUnmergedTree = true).performScrollTo()
            val suffixBounds = widestBoundsForText(suffix, substring = true)
            assertTrue(suffixBounds.width >= 72f, "suffix '$suffix' not visibly distinct")
        }
    }

    private fun widestBoundsForText(text: String, substring: Boolean = false): Rect {
        val nodes = compose.onAllNodesWithText(text, substring = substring, useUnmergedTree = false)
            .fetchSemanticsNodes() +
            compose.onAllNodesWithText(text, substring = substring, useUnmergedTree = true)
                .fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty(), "no node for '$text'")
        return nodes.maxBy { it.boundsInRoot.width }.boundsInRoot
    }

    @Test fun `selecting flush submits immediately with correct tag`() {
        selectAndAssert(flushLabel, ToiletsDisposalType.FLUSH)
    }

    @Test fun `selecting pit latrine submits immediately with correct tag`() {
        selectAndAssert(pitLabel, ToiletsDisposalType.PIT_LATRINE)
    }

    @Test fun `selecting chemical submits immediately with correct tag`() {
        selectAndAssert(chemicalLabel, ToiletsDisposalType.CHEMICAL)
    }

    private fun selectAndAssert(label: String, type: ToiletsDisposalType) {
        actions.clear()
        showForm()
        compose.onNodeWithText(label).performScrollTo().performClick()
        assertEquals(listOf<QuestAction<ToiletsDisposalType>>(Answer(type)), actions)
        val tags = element.tags.toMutableMap()
        quest.answerAppliedTo(type, element.tags).forEach { it.applyTo(tags) }
        assertEquals(type.osmValue, tags["toilets:disposal"])
    }

    private fun showForm() {
        Prefs.preferences = preferences
        compose.setContent { Content() }
    }
}