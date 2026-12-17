package de.westnordost.streetcomplete.overlays.traffic_sign

import android.app.Application
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.mapdata.Way
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.preferences.setLastPicked
import de.westnordost.streetcomplete.data.traffic_signs.TrafficSignCatalogues
import de.westnordost.streetcomplete.osm.traffic_sign.TrafficSignCombination
import de.westnordost.streetcomplete.osm.traffic_sign.TrafficSignTestData
import de.westnordost.streetcomplete.quests.traffic_sign.AddTrafficSignType
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.ui.common.quest.LocalElement
import de.westnordost.streetcomplete.ui.common.quest.LocalQuestType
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

/** The unverified proposals as shown in the real quest and overlay form for highway=path with
 *  DE:260,1026-36,1022-11: the classification as track, the independent access group, one
 *  checkbox per group, the reasons why something is not proposed */
@RunWith(RobolectricTestRunner::class)
// landscape: the sheet starts expanded, as on a device after pulling it up
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS-land")
@OptIn(ExperimentalTestApi::class)
class TrafficSignUnverifiedFormTest {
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
    private val issue = "DE:260,1026-36,1022-11"
    private val classification = "highway=track"
    private val access = "motor_vehicle=agricultural, mofa=yes"

    private val opened = mutableListOf<String>()
    private val uriHandler = object : UriHandler {
        override fun openUri(uri: String) { opened += uri }
    }

    @Before fun setUp() {
        opened.clear()
        Prefs.preferences = preferences
        preferences.expertMode = true
        // the signs are chosen like on the device: from the last used combinations
        preferences.setLastPicked("TrafficSignWayEditor", listOf(TrafficSignCombination(issue, issue)))
    }
    @After fun closeKoin() { testKoin.close() }

    private fun showQuest(element: Way) {
        val quest = AddTrafficSignType({ null })
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                MaterialTheme {
                    CompositionLocalProvider(LocalQuestType provides quest, LocalElement provides element, LocalUriHandler provides uriHandler) {
                        quest.Form(on = { }, element = element, geometry = pGeom(), countryInfo = CountryInfo(null, emptyList()))
                    }
                }
            }
        }
    }

    private fun showOverlay(element: Way) {
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                MaterialTheme {
                    CompositionLocalProvider(LocalElement provides element, LocalUriHandler provides uriHandler) {
                        TrafficSignOverlayForm(on = { }, way = element, geometry = pGeom(), country = "DE")
                    }
                }
            }
        }
    }

    private fun pickIssueSigns() {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("traffic-sign-last-picked"))).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("traffic-sign-last-picked"))).onFirst()
            .performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun checkbox(label: String): SemanticsNodeInteraction =
        compose.onNode(hasContentDescription(label) and hasAnyAncestor(hasTestTag("unverified-proposal-unverified:highway").or(hasTestTag("unverified-proposal-unverified:ban"))))

    private fun text(value: String) = compose.onNode(hasText(value), useUnmergedTree = true)

    private fun assertClassificationAndAccessGroup() {
        checkbox(classification).performScrollTo().assertIsDisplayed().assertIsOff().assertIsEnabled()
        checkbox(access).performScrollTo().assertIsDisplayed().assertIsOff().assertIsEnabled()
        text("2 tags together").assertExists()
        text("motor_vehicle=agricultural").assertExists()
        text("mofa=yes").assertExists()
        assertEquals0(hasText("No further properties are derived from this combination of signs."))
        checkbox(access).performScrollTo().performClick().assertIsOn()
        checkbox(classification).performScrollTo().assertIsOff().performClick().assertIsOn()
        checkbox(classification).performClick().assertIsOff()
        checkbox(access).performScrollTo().assertIsOn().performClick().assertIsOff()
    }

    private val path = way(nodes = listOf(1, 2, 3), tags = mapOf("highway" to "path"))
    private val complete = way(nodes = listOf(1, 2, 3), tags = mapOf("highway" to "path", "motor_vehicle" to "agricultural", "mofa" to "yes"))
    private val designated = way(nodes = listOf(1, 2, 3), tags = mapOf("highway" to "path", "bicycle" to "designated", "foot" to "designated", "segregated" to "no"))

    @Test fun `quest - classification and access group`() {
        showQuest(path)
        pickIssueSigns()
        assertClassificationAndAccessGroup()
    }

    @Test fun `overlay - classification and access group`() {
        showOverlay(path)
        pickIssueSigns()
        assertClassificationAndAccessGroup()
    }

    private fun assertClassificationAlone() {
        checkbox(classification).performScrollTo().assertIsDisplayed().assertIsOff().assertIsEnabled()
        assertEquals0(hasContentDescription(access))
        assertEquals0(hasText("Check access manually. The signs cannot resolve these restrictions."))
    }

    private fun assertEquals0(matcher: androidx.compose.ui.test.SemanticsMatcher) =
        kotlin.test.assertEquals(0, compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().size, matcher.description)

    @Test fun `quest - access tags already there - classification alone`() {
        showQuest(complete)
        pickIssueSigns()
        assertClassificationAlone()
    }

    @Test fun `overlay - access tags already there - classification alone`() {
        showOverlay(complete)
        pickIssueSigns()
        assertClassificationAlone()
    }

    private fun removal(tag: String): SemanticsNodeInteraction =
        compose.onNode(hasContentDescription(tag) and hasAnyAncestor(hasTestTag("unverified-proposal-unverified:remove:${tag.substringBefore('=')}")))

    private fun removalWiki(key: String): SemanticsNodeInteraction =
        compose.onNode(
            hasContentDescription("Open OSM wiki for this tag $key") and
                hasAnyAncestor(hasTestTag("unverified-proposal-unverified:remove:$key")) and
                hasClickAction(),
            useUnmergedTree = true,
        )

    private fun isStruckThrough(tag: String): Boolean {
        val node = compose.onNode(hasText(tag) and hasAnyAncestor(hasTestTag("unverified-proposal-unverified:remove:${tag.substringBefore('=')}")), useUnmergedTree = true)
            .fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single().layoutInput.style.textDecoration == TextDecoration.LineThrough
    }

    private fun assertActualReason() {
        assertClassificationAndAccessGroup()
        assertEquals0(hasText("Check designation and separation on site. These tags stay unchanged."))
        text("Remove possibly outdated tags").performScrollTo().assertIsDisplayed()
        text("Only apply if the situation on site matches.").assertExists()
        // one checkbox each, none checked in advance, the tag shown in full
        for (tag in listOf("segregated=no", "foot=designated", "bicycle=designated")) {
            removal(tag).performScrollTo().assertIsDisplayed().assertIsOff()
            kotlin.test.assertFalse(isStruckThrough(tag), tag)
        }
        // foot and bicycle only together with segregated
        removal("segregated=no").assertIsEnabled()
        removal("foot=designated").assertIsNotEnabled()
        removal("bicycle=designated").assertIsNotEnabled()
        removal("segregated=no").performClick().assertIsOn()
        kotlin.test.assertTrue(isStruckThrough("segregated=no"))
        removal("foot=designated").performScrollTo().assertIsEnabled().performClick().assertIsOn()
        kotlin.test.assertTrue(isStruckThrough("foot=designated"))
        kotlin.test.assertFalse(isStruckThrough("bicycle=designated"))
        // the wiki links work on their own, without changing the choice
        opened.clear()
        for (key in listOf("segregated", "foot", "bicycle")) {
            val tag = when (key) {
                "segregated" -> "segregated=no"
                "foot" -> "foot=designated"
                else -> "bicycle=designated"
            }
            removal(tag).performScrollTo()
            removalWiki(key).performScrollTo().assertIsDisplayed().performClick()
            compose.waitForIdle()
        }
        kotlin.test.assertEquals(3, opened.size)
        kotlin.test.assertTrue(opened.all { "wiki.openstreetmap.org" in it }, opened.toString())
        removal("segregated=no").assertIsOn()
        removal("foot=designated").assertIsOn()
        removal("bicycle=designated").assertIsOff()
        // checking foot again: no longer removed
        removal("foot=designated").performClick().assertIsOff()
        kotlin.test.assertFalse(isStruckThrough("foot=designated"))
        removal("segregated=no").assertIsOn()
        removal("foot=designated").assertIsOff()
        // declining segregated also declines what depends on it
        removal("foot=designated").performClick().assertIsOn()
        removal("segregated=no").performScrollTo().performClick().assertIsOff()
        removal("foot=designated").assertIsOff().assertIsNotEnabled()
    }

    @Test fun `overlay - corrected values and removal share one checkbox`() {
        showOverlay(way(nodes = listOf(1, 2, 3), tags = mapOf("highway" to "path", "motor_vehicle" to "no",
            "mofa" to "no", "motorcar" to "yes")))
        pickIssueSigns()
        for (tag in listOf("motor_vehicle=agricultural (was no)", "mofa=yes (was no)", "motorcar=yes will be removed")) {
            text(tag).performScrollTo().assertIsDisplayed()
        }
        checkbox("$access, − motorcar=yes").performScrollTo().assertIsOff().performClick().assertIsOn()
        checkbox(classification).assertIsOff()
    }

    @Test fun `quest - outdated tags can be removed`() {
        showQuest(designated)
        pickIssueSigns()
        assertActualReason()
    }

    @Test fun `overlay - outdated tags can be removed`() {
        showOverlay(designated)
        pickIssueSigns()
        assertActualReason()
    }
}
