package de.westnordost.streetcomplete.ui.poi_photo_ai

import android.app.Application
import androidx.compose.material.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.russhwolf.settings.ObservableSettings
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.meta.CountryInfos
import de.westnordost.streetcomplete.data.meta.IncompleteCountryInfo
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.edits.create.CreateNodeAction
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryAdd
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryChange
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryModify
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.ElementKey
import de.westnordost.streetcomplete.data.osm.mapdata.ElementType
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuestController
import de.westnordost.streetcomplete.data.osmnotes.edits.NotesWithEditsSource
import de.westnordost.streetcomplete.data.poi_photo_ai.OpenRouterPhotoTagClient
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagAnchor
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagCandidateTier
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPlaceCandidate
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPoi
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagProposalEngine
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagResponse
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagSuggestion
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetLoadState
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetResolveResult
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetResolver
import de.westnordost.streetcomplete.data.poi_photo_ai.TaginfoTagUsageClient
import de.westnordost.streetcomplete.data.preferences.OpenRouterApiKeyStore
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.quest.QuestTypeRegistry
import de.westnordost.streetcomplete.data.search.PhotonSearchClient
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.testutils.rel
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundaries
import de.westnordost.streetcomplete.util.platform.PlatformToaster
import dev.mokkery.answering.calls
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.matcher.any
import dev.mokkery.mock
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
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

/** The object is changed in OSM while the user edits the tags found by Photo AI */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS-w400dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoTagNestedEditorTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val preferences = inMemoryPrefs()
    private val boundaries = mock<CountryBoundaries> {
        every { isInAny(any(), any()) } returns true
        every { getIds(any()) } returns listOf("DE")
    }
    private val tags = mapOf("amenity" to "restaurant", "name" to "N")
    /** the object as it currently is in OSM */
    private var current: Element? = node(1, tags = tags)
    private var geometry: ElementGeometry? = pGeom()
    private val mapData = mock<MapDataWithEditsSource> {
        every { getGeometry(any(), any()) } calls { geometry }
        every { getWaysForNode(any()) } returns emptyList()
        every { get(any(), any()) } calls { current }
    }
    private val http = HttpClient(MockEngine { respond("") })
    private val viewModel by lazy {
        PhotoTagSessionViewModel(
            preferences, OpenRouterApiKeyStore(ApplicationProvider.getApplicationContext()), OpenRouterPhotoTagClient(http), mapData,
            PhotoTagTargetResolver(mapData, PhotonSearchClient(http), mock(), mock(), mock()),
        )
    }
    private val testKoin = koinApplication {
        modules(module {
            single { PhotoTagProposalEngine(get()) }
            single { TaginfoTagUsageClient(http) }
            single<PhotoTagSessionViewModel> { viewModel }
            single<PlatformToaster> { mock() }
            single<Preferences> { preferences }
            single<MapDataWithEditsSource> { mapData }
            single { FeatureDictionary.create(SystemFileSystem, "src/commonMain/composeResources/files/osmfeatures/default") }
            single { OpenRouterApiKeyStore(ApplicationProvider.getApplicationContext()) }
            single { CountryInfos(Res) }
            single<CountryBoundaries> { boundaries }
            single<CountryBoundaries>(named("NsiRegionBoundaries")) { boundaries }
            single {
                val notes = mock<NotesWithEditsSource> { every { getAllPositions(any()) } returns emptyList() }
                OsmQuestController(
                    mock(), mapData, notes, QuestTypeRegistry({ emptyList() }),
                    lazyOf(boundaries), preferences.prefs as ObservableSettings
                )
            }
        })
    }

    private val submitted = mutableListOf<Pair<Map<String, String>, StringMapChanges>>()
    /** new places, there must never be any for a selected existing object */
    private val created = mutableListOf<CreateNodeAction>()
    private val applied = mutableListOf<Map<String, String>>()
    private lateinit var session: PhotoTagSession

    @Before fun setUp() { Prefs.preferences = preferences }
    @After fun close() {
        testKoin.close()
        http.close()
    }

    private enum class Flow { Map, Places }

    private var showDeleted: Element? = null
    private val suggestions = mutableListOf(PhotoTagSuggestion("Pizza", "cuisine", "italian", "observed", "clear"))

    private fun show(
        flow: Flow,
        formTags: Map<String, String> = tags,
        entry: PhotoTagEntryPersist = PhotoTagEntryPersist(targetKeyType = "NODE", targetKeyId = 1, reviewBaseTags = tags, targetResolved = true),
    ) {
        val opened = current ?: showDeleted!!
        session = viewModel.open(if (flow == Flow.Map) "map" else "place:${opened.type}/1")
        session.bindResponse(
            PhotoTagResponse(pois = listOf(PhotoTagPoi(tags = suggestions.toList()))),
            session.fingerprint(null)
        )
        if (flow == Flow.Map) {
            session.entries[0] = entry
        }
        session.targetSearchAnchor[0] = pGeom().center
        session.targetResults[0] = PhotoTagTargetResolveResult(
            candidates = listOf(PhotoTagPlaceCandidate(ElementKey(ElementType.NODE, 1), "Selectable", tags, pGeom().center, PhotoTagCandidateTier.entries.first(), 0.0)),
            loadState = PhotoTagTargetLoadState.Ready,
            anchor = PhotoTagAnchor(pGeom().center, exact = true),
            autoTarget = null,
            newPoiPin = pGeom().center,
        )
        session.step = PhotoTagFlowStep.Review
        val host = when (flow) {
            Flow.Map -> PhotoTagHost.MapSurvey(
                gps = { null }, mapCenter = { pGeom().center }, onFocusMap = {},
                onSubmitExisting = { element, changes, done -> submitted += element.tags to changes; done() },
                onSubmitNew = { action, done -> created += action; done() },
            )
            Flow.Places -> PhotoTagHost.Places(
                element = opened, baseTags = { formTags }, defaultPin = null,
                onSubmitExisting = { element, changes -> submitted += element.tags to changes },
                onApplyTags = { _, tags -> applied += tags },
            )
        }
        compose.setContent {
            KoinIsolatedContext(testKoin) {
                MaterialTheme {
                    PhotoTagForm(host, CountryInfo("DE", listOf(IncompleteCountryInfo(officialLanguages = listOf("de")))), onDismiss = {})
                }
            }
        }
        compose.waitForIdle()
    }

    private val ok get() = compose.onNodeWithContentDescription("OK")
    private fun clickOk() { ok.performClick(); compose.waitForIdle() }
    private fun assertNothingSubmitted() {
        assertEquals(emptyList(), submitted)
        assertEquals(emptyList(), created)
        assertEquals(emptyList(), applied)
    }
    private val deletedMessage = hasText("This object no longer exists", substring = true)
    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }
    private fun openEditor() { compose.onNodeWithText("View / edit tags").performClick(); compose.waitForIdle() }
    private fun changeInOsm(tags: Map<String, String>) { current = node(1, tags = tags) }
    private fun field(text: String) = compose.onAllNodes(hasSetTextAction() and hasText(text)).onFirst()
    private fun add(key: String, value: String) {
        compose.onNodeWithContentDescription("add tag").performClick()
        compose.waitForIdle()
        field("").performTextReplacement(key)
        field("").performTextReplacement(value)
    }
    private fun shownRows(): List<String> =
        compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            .sortedWith(compareBy({ it.positionInRoot.y }, { it.positionInRoot.x }))
            .map { it.config[SemanticsProperties.EditableText].text }
            .chunked(2) { (k, v) -> "$k=$v" }
    private fun assertSubmitted(osTags: Map<String, String>, vararg changes: StringMapEntryChange) {
        val (tags, submittedChanges) = submitted.single()
        assertEquals(osTags, tags)
        assertEquals(changes.toSet(), submittedChanges.changes.toSet())
    }

    private val name = StringMapEntryModify("name", "N", "Mine")
    private val phone = StringMapEntryAdd("phone", "123")
    private val cuisine = StringMapEntryAdd("cuisine", "italian")

    private fun keepsEditsOnUnrelatedChanges(flow: Flow) {
        show(flow)
        openEditor()
        field("N").performTextReplacement("Mine")
        add("phone", "123")

        val withWheelchair = tags + ("wheelchair" to "yes")
        changeInOsm(withWheelchair)
        clickOk()
        assertEquals(emptyList(), submitted)
        assertEquals(listOf("amenity=restaurant", "cuisine=italian", "name=Mine", "phone=123", "wheelchair=yes"), shownRows())
        compose.onNodeWithText("Your edits have been kept", substring = true).assertExists()

        // and once more: one tag deleted, another one added
        val withNote = tags + ("note" to "x")
        changeInOsm(withNote)
        clickOk()
        assertEquals(emptyList(), submitted)
        assertEquals(listOf("amenity=restaurant", "cuisine=italian", "name=Mine", "note=x", "phone=123"), shownRows())

        clickOk()
        assertSubmitted(withNote, name, phone, cuisine)
    }
    @Test fun `map - edits are kept on unrelated changes`() = keepsEditsOnUnrelatedChanges(Flow.Map)
    @Test fun `places - edits are kept on unrelated changes`() = keepsEditsOnUnrelatedChanges(Flow.Places)

    private fun asksOnConflict(flow: Flow) {
        show(flow)
        openEditor()
        field("N").performTextReplacement("Mine")
        field("italian").performTextReplacement("pizza")
        val theirs = tags + mapOf("name" to "Theirs", "cuisine" to "greek")
        changeInOsm(theirs)
        clickOk()
        assertEquals(listOf("amenity=restaurant", "cuisine=pizza", "name=Mine"), shownRows())
        compose.onNodeWithText("“cuisine” is “greek” in OSM").assertExists()
        compose.onNodeWithText("“name” is “Theirs” in OSM").assertExists()
        ok.assertDoesNotExist()

        // the one shown first is the one above the first button
        val cuisineIsFirst = compose.onNodeWithText("“cuisine” is “greek” in OSM").fetchSemanticsNode().positionInRoot.y <
            compose.onNodeWithText("“name” is “Theirs” in OSM").fetchSemanticsNode().positionInRoot.y
        compose.onAllNodes(hasText("Use current data"))[if (cuisineIsFirst) 0 else 1].performClick()
        ok.assertDoesNotExist()
        assertEquals(listOf("amenity=restaurant", "cuisine=greek", "name=Mine"), shownRows())
        compose.onNodeWithText("Keep my edit").performClick()
        compose.waitForIdle()
        clickOk()
        assertSubmitted(theirs, StringMapEntryModify("name", "Theirs", "Mine"))
    }
    @Test fun `map - user decides on conflicts`() = asksOnConflict(Flow.Map)
    @Test fun `places - user decides on conflicts`() = asksOnConflict(Flow.Places)

    private fun cancelLeadsToCurrentReview(flow: Flow) {
        show(flow)
        openEditor()
        field("N").performTextReplacement("Mine")
        val fresh = tags + ("wheelchair" to "yes")
        changeInOsm(fresh)
        clickOk()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("Discard").performClick()
        compose.waitForIdle()
        assertEquals(PhotoTagFlowStep.Review, session.step)

        openEditor()
        assertEquals(listOf("amenity=restaurant", "cuisine=italian", "name=N", "wheelchair=yes"), shownRows())
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        clickOk()
        assertSubmitted(fresh, cuisine)
    }
    @Test fun `map - cancelling returns to the review of the current tags`() = cancelLeadsToCurrentReview(Flow.Map)
    @Test fun `places - cancelling returns to the review of the current tags`() = cancelLeadsToCurrentReview(Flow.Places)

    private fun unchangedObjectAndDuplicateKeys(flow: Flow) {
        show(flow)
        openEditor()
        add("name", "Mine")
        ok.assertDoesNotExist()
        field("Mine").performTextReplacement("Other")
        compose.onAllNodes(hasSetTextAction() and hasText("name"))[1].performTextReplacement("alt_name")
        clickOk()
        assertSubmitted(tags, cuisine, StringMapEntryAdd("alt_name", "Other"))
    }
    @Test fun `map - unchanged object, duplicate keys are blocked`() = unchangedObjectAndDuplicateKeys(Flow.Map)
    @Test fun `places - unchanged object, duplicate keys are blocked`() = unchangedObjectAndDuplicateKeys(Flow.Places)

    private fun keepsEditsIfDeleted(flow: Flow) {
        show(flow)
        openEditor()
        field("N").performTextReplacement("Mine")
        current = null
        ok.performClick()
        compose.waitUntilAtLeastOneExists(hasText("This object no longer exists", substring = true), 5_000)
        assertEquals(emptyList(), submitted)
        assertEquals(listOf("amenity=restaurant", "cuisine=italian", "name=Mine"), shownRows())
    }
    @Test fun `map - edits are kept if the object was deleted`() = keepsEditsIfDeleted(Flow.Map)
    @Test fun `places - edits are kept if the object was deleted`() = keepsEditsIfDeleted(Flow.Places)

    @Test fun `places - conflict with an edit in the form is not overwritten by saving the review`() {
        show(Flow.Places, formTags = tags + ("name" to "Mine"))
        val theirs = tags + mapOf("name" to "Theirs", "wheelchair" to "yes")
        changeInOsm(theirs)
        clickOk()
        assertEquals(emptyList(), submitted)
        assertEquals(PhotoTagFlowStep.Review, session.step)
        clickOk()
        assertEquals(emptyList(), submitted)
        assertEquals(PhotoTagFlowStep.EditTags, session.step)
        assertEquals(listOf("amenity=restaurant", "cuisine=italian", "name=Mine", "wheelchair=yes"), shownRows())
        compose.onNodeWithText("“name” is “Theirs” in OSM").assertExists()
        compose.onNodeWithText("Keep my edit").performClick()
        compose.waitForIdle()
        clickOk()
        assertSubmitted(theirs, StringMapEntryModify("name", "Theirs", "Mine"), cuisine)
    }

    @Test fun `places - saving the review keeps form edits and unrelated changes`() {
        show(Flow.Places, formTags = tags + ("name" to "Mine"))
        val fresh = tags + ("wheelchair" to "yes")
        changeInOsm(fresh)
        clickOk()
        clickOk()
        assertSubmitted(fresh, name, cuisine)
    }

    //region object does not exist or has no tags anymore

    private fun existingObjectWithoutTagsIsNotDeleted(flow: Flow) {
        show(flow)
        openEditor()
        field("N").performTextReplacement("Mine")
        changeInOsm(emptyMap())
        ok.performClick()
        compose.waitUntilAtLeastOneExists(hasText("is not tagged as a place anymore", substring = true), 5_000)
        compose.onNode(deletedMessage).assertDoesNotExist()
        assertNothingSubmitted()
        assertEquals(listOf("cuisine=italian", "name=Mine"), shownRows())
        compose.onNodeWithText("“name” is not set in OSM").assertExists()
        ok.assertDoesNotExist()
        compose.onNodeWithText("Keep my edit").performClick()
        compose.waitForIdle()
        clickOk()
        assertSubmitted(emptyMap(), StringMapEntryAdd("name", "Mine"), cuisine)
        assertEquals(emptyList(), created)
    }
    @Test fun `map - object without tags is not deleted`() = existingObjectWithoutTagsIsNotDeleted(Flow.Map)
    @Test fun `places - object without tags is not deleted`() = existingObjectWithoutTagsIsNotDeleted(Flow.Places)

    private fun reviewIsBasedOnObjectWithoutTags(flow: Flow) {
        show(flow)
        changeInOsm(emptyMap())
        clickOk()
        assertNothingSubmitted()
        assertEquals(PhotoTagFlowStep.Review, session.step)
        openEditor()
        // nothing of what was deleted in OSM is added again
        assertEquals(listOf("cuisine=italian"), shownRows())
        back()
        clickOk()
        assertSubmitted(emptyMap(), cuisine)
    }
    @Test fun `map - review of object without tags`() = reviewIsBasedOnObjectWithoutTags(Flow.Map)
    @Test fun `places - review of object without tags`() = reviewIsBasedOnObjectWithoutTags(Flow.Places)

    private fun deletedBeforeSaving(flow: Flow, click: () -> Unit) {
        show(flow)
        current = null
        click()
        compose.waitForIdle()
        assertNothingSubmitted()
        assertEquals(if (flow == Flow.Map) PhotoTagFlowStep.Target else PhotoTagFlowStep.Review, session.step)
        assertEquals(false, session.entry(0).saved)
        compose.waitUntilAtLeastOneExists(deletedMessage, 5_000)
    }
    @Test fun `map - deleted before saving the review`() = deletedBeforeSaving(Flow.Map) { ok.performClick() }
    @Test fun `places - deleted before saving the review`() = deletedBeforeSaving(Flow.Places) { ok.performClick() }
    @Test fun `map - deleted before opening the editor`() = deletedBeforeSaving(Flow.Map) { compose.onNodeWithText("View / edit tags").performClick() }
    @Test fun `places - deleted before opening the editor`() = deletedBeforeSaving(Flow.Places) { compose.onNodeWithText("View / edit tags").performClick() }

    @Test fun `map - deleted before entering the review`() {
        val opened = current
        current = null
        showDeleted = opened
        show(Flow.Map)
        assertNothingSubmitted()
        assertEquals(PhotoTagFlowStep.Target, session.step)
        // coming back to it does not make it a new place either
        compose.runOnUiThread { session.step = PhotoTagFlowStep.Review }
        compose.waitForIdle()
        assertEquals(PhotoTagFlowStep.Target, session.step)
        compose.runOnUiThread { session.step = PhotoTagFlowStep.EditTags }
        compose.waitForIdle()
        assertEquals(PhotoTagFlowStep.Target, session.step)
        assertNothingSubmitted()
    }

    @Test fun `map - leaving the editor of a deleted object leads to selecting another target`() {
        show(Flow.Map)
        openEditor()
        field("N").performTextReplacement("Mine")
        current = null
        repeat(2) { clickOk() }
        assertEquals(listOf("amenity=restaurant", "cuisine=italian", "name=Mine"), shownRows())
        back()
        compose.onNodeWithText("Discard").performClick()
        compose.waitForIdle()
        assertEquals(PhotoTagFlowStep.Target, session.step)
        assertNothingSubmitted()
    }

    @Test fun `map - deleted object cannot be selected`() {
        showDeleted = current
        current = null
        show(Flow.Map, entry = PhotoTagEntryPersist())
        assertEquals(PhotoTagFlowStep.Target, session.step)
        compose.onNode(deletedMessage).assertDoesNotExist()
        compose.onNodeWithText("Selectable", substring = true).performClick()
        compose.waitUntilAtLeastOneExists(deletedMessage, 5_000)
        assertEquals(PhotoTagFlowStep.Target, session.step)
        assertEquals(null, session.entry(0).targetKeyId)
        assertNothingSubmitted()
    }

    private fun wayOrRelationIsDeletedWhileEditing(flow: Flow, element: Element) {
        current = element
        show(flow, entry = PhotoTagEntryPersist(targetKeyType = element.type.name, targetKeyId = 1, reviewBaseTags = tags, targetResolved = true))
        openEditor()
        field("N").performTextReplacement("Mine")
        current = null
        geometry = null
        // both recompose the form
        add("phone", "123")
        repeat(2) { clickOk() }
        compose.waitUntilAtLeastOneExists(deletedMessage, 5_000)
        assertEquals(listOf("amenity=restaurant", "cuisine=italian", "name=Mine", "phone=123"), shownRows())
        assertNothingSubmitted()
        back()
        compose.onNodeWithText("Discard").performClick()
        compose.waitForIdle()
        assertEquals(if (flow == Flow.Map) PhotoTagFlowStep.Target else PhotoTagFlowStep.Review, session.step)
        assertNothingSubmitted()
    }
    @Test fun `map - way is deleted while editing`() = wayOrRelationIsDeletedWhileEditing(Flow.Map, way(1, tags = tags))
    @Test fun `places - way is deleted while editing`() = wayOrRelationIsDeletedWhileEditing(Flow.Places, way(1, tags = tags))
    @Test fun `map - relation is deleted while editing`() = wayOrRelationIsDeletedWhileEditing(Flow.Map, rel(1, tags = tags))

    private fun geometryIsMissingBeforeEditing(flow: Flow, element: Element) {
        current = element
        geometry = null
        show(flow, entry = PhotoTagEntryPersist(targetKeyType = element.type.name, targetKeyId = 1, reviewBaseTags = tags, targetResolved = true))
        openEditor()
        compose.onNode(deletedMessage).assertExists()
        field("N").performTextReplacement("Mine")
        assertEquals(listOf("amenity=restaurant", "cuisine=italian", "name=Mine"), shownRows())
        ok.assertDoesNotExist()
        back()
        compose.onNodeWithText("Discard").performClick()
        compose.waitForIdle()
        assertEquals(PhotoTagFlowStep.Review, session.step)
        assertNothingSubmitted()
    }
    @Test fun `map - geometry of way is missing before editing`() = geometryIsMissingBeforeEditing(Flow.Map, way(1, tags = tags))
    @Test fun `places - geometry of relation is missing before editing`() = geometryIsMissingBeforeEditing(Flow.Places, rel(1, tags = tags))

    @Test fun `map - new place is still created`() {
        suggestions += PhotoTagSuggestion("Pizza", "amenity", "restaurant", "observed", "clear")
        val pin = pGeom().center
        val entry = PhotoTagEntryPersist(newPinLat = pin.latitude, newPinLon = pin.longitude, targetResolved = true)
        show(Flow.Map, entry = entry)
        openEditor()
        add("phone", "123")
        clickOk()
        assertEquals(mapOf("amenity" to "restaurant", "cuisine" to "italian", "phone" to "123"), created.single().tags)
        assertEquals(emptyList(), submitted)
    }

    //endregion
}
