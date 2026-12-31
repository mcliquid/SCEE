package de.westnordost.streetcomplete.screens.main.bottom_sheet

import android.app.Application
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ApplicationProvider
import com.russhwolf.settings.ObservableSettings
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfos
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryAdd
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryDelete
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryModify
import de.westnordost.streetcomplete.data.osm.mapdata.MutableMapDataWithGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Way
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuestController
import de.westnordost.streetcomplete.data.osmnotes.edits.NotesWithEditsSource
import de.westnordost.streetcomplete.data.preferences.OpenRouterApiKeyStore
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.quest.QuestTypeRegistry
import de.westnordost.streetcomplete.quests.air_pump.AddAirCompressor
import de.westnordost.streetcomplete.quests.railway_crossing.AddRailwayCrossingBarrier
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundaries
import dev.mokkery.answering.calls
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
                    mock(), mapData, notes, QuestTypeRegistry({ listOf(0 to AddAirCompressor(), 1 to AddRailwayCrossingBarrier()) }),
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

    //region rows with the same key

    private val duplicateKeyError = "Each key can only be used once. Rename or delete the marked rows."
    private val focused get() = compose.onNode(hasSetTextAction() and isFocused())
    private fun delete(row: Int) = compose.onAllNodes(hasContentDescription("Delete"))[row].performClick()
    private fun keyField(row: Int) = compose.onAllNodes(hasSetTextAction())[row * 2]

    /** "key=value" of each row in the order as displayed */
    private fun shownRows(): List<String> =
        compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            .sortedWith(compareBy({ it.positionInRoot.y }, { it.positionInRoot.x }))
            .map { it.config[SemanticsProperties.EditableText].text }
            .chunked(2) { (k, v) -> "$k=$v" }

    @Test fun `typing a longer key past an existing key keeps the existing row`() {
        compose.setContent { Editor(mapOf("name" to "Original", "shop" to "tea")) }
        addRow()
        for (i in 1.."name:en".length) {
            val typed = "name:en".take(i)
            focused.performTextReplacement(typed)
            assertEquals(listOf("name=Original", "shop=tea", "$typed="), shownRows())
            field(typed).assertExists()
            assertEquals(if (typed == "name") listOf("name", "name") else emptyList(), shownErrors())
        }
        focused.assertTextContains("name:en")
        field("").performTextReplacement("English")
        ok.performClick()
        assertEquals(StringMapChanges(setOf(StringMapEntryAdd("name:en", "English"))), confirmed.single())
    }

    @Test fun `renaming to an existing key blocks confirmation, rows can be edited and deleted on their own`() {
        compose.setContent { Editor(mapOf("alt_name" to "A", "name" to "N", "shop" to "tea")) }
        field("alt_name").performClick()
        field("alt_name").performTextReplacement("name")
        assertEquals(listOf("name=A", "name=N", "shop=tea"), shownRows())
        assertEquals(listOf("name", "name"), shownErrors())
        compose.onNodeWithText(duplicateKeyError).assertExists()
        ok.assertDoesNotExist()

        field("A").performTextReplacement("B")
        assertEquals(listOf("name=B", "name=N", "shop=tea"), shownRows())
        repeat(2) { delete(1) }
        assertEquals(listOf("name=B", "shop=tea"), shownRows())
        assertEquals(emptyList(), shownErrors())
        compose.onNodeWithText(duplicateKeyError).assertDoesNotExist()
        ok.performClick()
        assertEquals(
            StringMapChanges(setOf(StringMapEntryDelete("alt_name", "A"), StringMapEntryModify("name", "N", "B"))),
            confirmed.single()
        )
    }

    @Test fun `same key with same value and removed whitespace are not merged either`() {
        compose.setContent { Editor(mapOf("name" to "A"), mapOf("name" to "A", "name " to "A", "operator" to "C")) }
        field("name ").performTextReplacement("name")
        assertEquals(listOf("name=A", "name=A", "operator=C"), shownRows())
        assertEquals(listOf("name", "name"), shownErrors())
        ok.assertDoesNotExist()
    }

    @Test fun `rows with the same key survive restoration`() {
        val tester = StateRestorationTester(compose)
        tester.setContent { Editor(mapOf("alt_name" to "A", "name" to "N", "shop" to "tea")) }
        field("shop").performTextReplacement("name")
        tester.emulateSavedInstanceStateRestore()
        assertEquals(listOf("alt_name=A", "name=N", "name=tea"), shownRows())
        assertEquals(listOf("name", "name"), shownErrors())
        ok.assertDoesNotExist()
        addRow()
        assertEquals(listOf("alt_name=A", "name=N", "name=tea", "="), shownRows())
    }

    @Test fun `value of a row with cleared key is kept when there is or will be a blank row`() {
        compose.setContent { Editor(mapOf("name" to "Original", "shop" to "tea")) }
        field("name").performTextReplacement("")
        addRow()
        assertEquals(listOf("=Original", "shop=tea", "="), shownRows())
        ok.assertDoesNotExist()
        keyField(0).performTextReplacement("name")
        keyField(0).performTextReplacement("")
        assertEquals(listOf("=Original", "shop=tea", "="), shownRows())
        ok.assertDoesNotExist()
    }

    @Test fun `focus stays on its row when a row above is deleted`() {
        compose.setContent { Editor(mapOf("aa" to "1", "name" to "N", "shop" to "tea")) }
        field("name").performClick()
        repeat(2) { delete(0) }
        assertEquals(listOf("name=N", "shop=tea"), shownRows())
        focused.assertTextContains("name")
    }

    @Test fun `quests and photo recognition are disabled while keys are not unique`() {
        preferences.putBoolean(Prefs.POI_PHOTO_AI_ENABLED, true)
        preferences.putBoolean(Prefs.POI_PHOTO_AI_DISCLOSURE_V2_ACCEPTED, true)
        ApplicationProvider.getApplicationContext<Application>()
            .getSharedPreferences("openrouter_api_key", 0).edit().putString("encrypted_key", "x").commit()
        val photo = compose.onNodeWithContentDescription("Recognize tags from photo")
        val quest = compose.onNodeWithContentDescription("AddAirCompressor")
        val questButton = compose.onNode(hasClickAction() and hasContentDescription("AddAirCompressor"))

        compose.setContent { Editor(mapOf("amenity" to "fuel", "name" to "N", "operator" to "O")) }
        compose.waitUntilAtLeastOneExists(hasContentDescription("AddAirCompressor"), 10_000)
        photo.assertIsEnabled()
        questButton.assertIsEnabled()

        field("operator").performTextReplacement("name")
        photo.assertIsNotEnabled()
        questButton.assertIsNotEnabled()
        quest.performClick()
        assertEquals(listOf("amenity=fuel", "name=N", "name=O"), shownRows())

        field("name").performTextReplacement("operator")
        photo.assertIsEnabled()
        questButton.assertIsEnabled()
        quest.performClick()
        compose.onNodeWithText("Yes").performClick()
        compose.waitForIdle()
        assertEquals(listOf("amenity", "check_date:compressed_air", "compressed_air", "name", "operator"), shownKeys())
        field("N").assertExists()
        field("O").assertExists()
    }

    //endregion

    //region acting on an outdated state

    /** Changes the text and clicks OK before the form is recomposed */
    private fun replaceAndClickOkInSameFrame(text: String, newText: String) {
        val setText = field(text).fetchSemanticsNode().config[SemanticsActions.SetText].action!!
        val clickOk = ok.fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnUiThread { setText(AnnotatedString(newText)); clickOk() }
        compose.waitForIdle()
    }

    @Test fun `OK does nothing if the draft just became invalid or unchanged`() {
        compose.setContent { Editor(mapOf("name" to "A", "shop" to "tea")) }
        for ((text, newText) in listOf("B" to "", "B" to "A", "shop" to "name", "shop" to "name ", "shop" to "", "shop" to "a b")) {
            field("A").performTextReplacement("B")
            replaceAndClickOkInSameFrame(text, newText)
            assertEquals(emptyList(), confirmed, "$text -> $newText")
            // restore for the next one
            if (text == "B") field(newText).performTextReplacement("A")
            else { keyField(1).performTextReplacement("shop"); field("B").performTextReplacement("A") }
        }
        field("A").performTextReplacement("B")
        ok.performClick()
        assertEquals(StringMapChanges(setOf(StringMapEntryModify("name", "A", "B"))), confirmed.single())
    }

    private fun quest(name: String = "AddAirCompressor") = compose.onNodeWithContentDescription(name)
    private fun waitForQuests(name: String = "AddAirCompressor") {
        compose.waitUntilAtLeastOneExists(hasContentDescription(name), 10_000)
        Thread.sleep(1000) // also wait for the delayed update
        compose.waitForIdle()
    }

    @Test fun `quest that does not apply anymore cannot be opened before it disappears`() {
        compose.setContent { Editor(mapOf("amenity" to "fuel", "name" to "N")) }
        waitForQuests()
        field("fuel").performTextReplacement("cafe")
        quest().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Yes").assertDoesNotExist()
        assertEquals(listOf("amenity=cafe", "name=N"), shownRows())
    }

    @Test fun `resolving a key conflict does not make an outdated quest available`() {
        compose.setContent { Editor(mapOf("amenity" to "fuel", "name" to "N", "zz" to "1")) }
        waitForQuests()
        field("zz").performTextReplacement("amenity")
        field("fuel").performTextReplacement("cafe")
        Thread.sleep(1000)
        compose.waitForIdle()
        keyField(2).performTextReplacement("operator")
        quest().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Yes").assertDoesNotExist()
    }

    @Test fun `quest depending on surrounding data is checked again before it is opened`() {
        val surroundings = mutableListOf<Way>()
        every { mapData.getMapDataWithGeometry(any()) } calls {
            MutableMapDataWithGeometry().apply { surroundings.forEach { put(it, null) } }
        }
        compose.setContent { Editor(mapOf("name" to "N", "railway" to "level_crossing")) }
        waitForQuests("AddRailwayCrossingBarrier")
        val form = hasText("What barriers are used", substring = true)

        surroundings += way(1, listOf(1, 2), mapOf("railway" to "tram"))
        field("N").performTextReplacement("M")
        quest("AddRailwayCrossingBarrier").performClick()
        Thread.sleep(300)
        compose.waitForIdle()
        compose.onNode(form).assertDoesNotExist()

        surroundings.clear()
        field("M").performTextReplacement("O")
        quest("AddRailwayCrossingBarrier").performClick()
        compose.waitUntilAtLeastOneExists(form, 5_000)
    }

    @Test fun `quest that is not in the updated quests is checked again`() {
        val surroundings = mutableListOf<Way>()
        every { mapData.getMapDataWithGeometry(any()) } calls {
            MutableMapDataWithGeometry().apply { surroundings.forEach { put(it, null) } }
        }
        compose.setContent { Editor(mapOf("name" to "N", "railway" to "level_crossing")) }
        waitForQuests("AddRailwayCrossingBarrier")
        surroundings += way(1, listOf(1, 2), mapOf("railway" to "tram"))
        field("N").performTextReplacement("M")
        compose.waitForIdle()
        // quests are updated in the background, but the old ones are still shown
        compose.mainClock.autoAdvance = false
        Thread.sleep(2000)
        val clickQuest = compose.onNode(hasClickAction() and hasContentDescription("AddRailwayCrossingBarrier"))
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnUiThread { clickQuest() }
        compose.mainClock.autoAdvance = true
        Thread.sleep(300)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("AddRailwayCrossingBarrier").assertDoesNotExist()
        compose.onNode(hasText("What barriers are used", substring = true)).assertDoesNotExist()
    }

    @Test fun `wiki button opens the tag of the focused row`() {
        val opened = mutableListOf<String>()
        val uriHandler = object : UriHandler { override fun openUri(uri: String) { opened += uri } }
        fun openedWiki(): String? {
            opened.clear()
            compose.onNodeWithContentDescription("Open OSM wiki for this tag").performClick()
            compose.waitForIdle()
            return opened.singleOrNull()?.substringAfterLast("/")
        }
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                Editor(mapOf("aa" to "1", "amenity" to "fuel", "name" to "N"))
            }
        }
        waitForQuests()
        field("name").performClick()
        val name = openedWiki()!!
        field("name").performTextReplacement("operator")
        val operator = openedWiki()
        assertEquals(name.replace("name", "operator"), operator)
        field("N").performClick()
        field("N").performTextReplacement("Shell")
        assertEquals(operator, openedWiki())
        repeat(2) { delete(0) }
        assertEquals(listOf("amenity=fuel", "operator=Shell"), shownRows())
        assertEquals(operator, openedWiki())

        // known values have their own page
        field("fuel").performClick()
        assertEquals("Tag:amenity%3Dfuel", openedWiki())
        field("fuel").performTextReplacement("cafe")
        assertEquals("Tag:amenity%3Dcafe", openedWiki())
        field("cafe").performTextReplacement("")
        assertEquals("Key:amenity", openedWiki())
        field("").performTextReplacement("fuel")
        assertEquals("Tag:amenity%3Dfuel", openedWiki())

        field("operator").performClick()
        repeat(2) { delete(1) }
        assertEquals(listOf("amenity=fuel"), shownRows())
        assertEquals(null, openedWiki())

        field("amenity").performClick()
        quest().performClick()
        compose.onNodeWithText("Yes").performClick()
        compose.waitForIdle()
        assertEquals(null, openedWiki())
    }

    //endregion

    //region changes made in OSM while editing

    @Test fun `confirming the current value in a quest protects it until upload`() {
        compose.setContent { Editor(mapOf("amenity" to "fuel", "compressed_air" to "yes", "check_date:compressed_air" to "2005-01-01")) }
        waitForQuests()
        quest().performClick()
        compose.onNodeWithText("Yes").performClick()
        compose.waitForIdle()
        ok.performClick()
        val changes = confirmed.single()
        assertEquals(setOf("compressed_air", "check_date:compressed_air"), changes.changes.map { it.key }.toSet())
        val current = mapOf("amenity" to "fuel", "compressed_air" to "no", "check_date:compressed_air" to "2005-01-01")
        assertEquals(true, changes.hasConflictsTo(current))
    }

    @Test fun `restored draft does not revert newer changes`() {
        val tester = StateRestorationTester(compose)
        var osTags = mapOf("amenity" to "cafe", "name" to "Old", "note" to "x", "phone" to "1")
        tester.setContent { Editor(osTags) }
        field("1").performTextReplacement("2")

        osTags = mapOf("amenity" to "cafe", "name" to "New", "phone" to "1", "wheelchair" to "yes")
        tester.emulateSavedInstanceStateRestore()
        assertEquals(listOf("amenity=cafe", "name=New", "phone=2", "wheelchair=yes"), shownRows())
        compose.onNodeWithText("Your edits have been kept", substring = true).assertExists()
        ok.performClick()
        val changes = confirmed.single()
        assertEquals(StringMapChanges(setOf(StringMapEntryModify("phone", "1", "2"))), changes)
        // still protected until upload
        assertEquals(true, changes.hasConflictsTo(osTags + ("phone" to "3")))
    }

    @Test fun `restored draft asks what to do with tags also changed by someone else`() {
        val tester = StateRestorationTester(compose)
        var osTags = mapOf("amenity" to "cafe", "name" to "Old", "phone" to "1")
        tester.setContent { Editor(osTags) }
        field("1").performTextReplacement("2")
        field("Old").performTextReplacement("Mine")

        osTags = mapOf("amenity" to "cafe", "name" to "Theirs")
        tester.emulateSavedInstanceStateRestore()
        assertEquals(listOf("amenity=cafe", "name=Mine", "phone=2"), shownRows())
        assertEquals(listOf("name", "phone"), shownErrors())
        compose.onNodeWithText("“name” is “Theirs” in OSM").assertExists()
        compose.onNodeWithText("“phone” is not set in OSM").assertExists()
        compose.onNodeWithText("You have “Mine”").assertExists()
        compose.onNodeWithText("You have “2”").assertExists()
        ok.assertDoesNotExist()

        // not decided on by restoring again
        tester.emulateSavedInstanceStateRestore()
        ok.assertDoesNotExist()
        compose.onAllNodes(hasText("Use current data"))[0].performClick()
        ok.assertDoesNotExist()
        compose.onNodeWithText("Keep my edit").performClick()
        assertEquals(listOf("amenity=cafe", "name=Theirs", "phone=2"), shownRows())
        assertEquals(emptyList(), shownErrors())
        ok.performClick()
        assertEquals(StringMapChanges(setOf(StringMapEntryAdd("phone", "2"))), confirmed.single())
    }

    @Test fun `current data cannot replace several rows with the same key`() {
        val tester = StateRestorationTester(compose)
        var osTags = mapOf("name" to "A", "phone" to "1")
        tester.setContent { Editor(osTags) }
        field("A").performTextReplacement("mine")
        field("1").performTextReplacement("2")
        field("phone").performTextReplacement("name")

        osTags = mapOf("name" to "B", "phone" to "1")
        tester.emulateSavedInstanceStateRestore()
        assertEquals(listOf("name=2", "name=mine"), shownRows().sorted())
        compose.onNodeWithText("“name” is “B” in OSM").assertExists()
        compose.onNodeWithText("Several rows are for “name”", substring = true).assertExists()
        compose.onNodeWithText("Use current data").assertDoesNotExist()
        compose.onNodeWithText("Keep my edit").assertDoesNotExist()

        keyField(shownRows().indexOf("name=2")).performTextReplacement("phone")
        compose.onNodeWithText("You have “mine”").assertExists()
        ok.assertDoesNotExist()
        compose.onNodeWithText("Use current data").performClick()
        assertEquals(listOf("name=B", "phone=2"), shownRows())
        ok.performClick()
        assertEquals(StringMapChanges(setOf(StringMapEntryModify("phone", "1", "2"))), confirmed.single())
    }

    @Test fun `malformed tags do not block other edits and are not cleaned up`() {
        compose.setContent { Editor(mapOf("name" to " A ", "name " to "B", "my key" to "C", "phone" to "1")) }
        assertEquals(emptyList(), shownErrors())
        ok.assertDoesNotExist()
        field("1").performTextReplacement("2")
        ok.performClick()
        assertEquals(StringMapChanges(setOf(StringMapEntryModify("phone", "1", "2"))), confirmed.single())

        // editing their value is not blocked either, but a new key like that is
        field("C").performTextReplacement("D")
        ok.performClick()
        assertEquals(setOf(StringMapEntryModify("phone", "1", "2"), StringMapEntryModify("my key", "C", "D")), confirmed.last().changes.toSet())
        field("phone").performTextReplacement("my phone")
        ok.assertDoesNotExist()
    }

    //endregion
}
