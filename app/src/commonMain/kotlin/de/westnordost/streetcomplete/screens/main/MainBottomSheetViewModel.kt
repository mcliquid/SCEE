package de.westnordost.streetcomplete.screens.main

import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import de.westnordost.osmfeatures.Feature
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.externalsource.ExternalSourceQuestController
import de.westnordost.streetcomplete.data.location.SurveyChecker
import de.westnordost.streetcomplete.data.osm.edits.ElementEditAction
import de.westnordost.streetcomplete.data.osm.edits.ElementEditType
import de.westnordost.streetcomplete.data.osm.edits.ElementEditsController
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.BoundingBox
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osm.mapdata.LazyMapDataWithGeometry
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuest
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuestSource
import de.westnordost.streetcomplete.data.osmnotes.Note
import de.westnordost.streetcomplete.data.osmnotes.edits.NoteEditAction
import de.westnordost.streetcomplete.data.osmnotes.edits.NoteEditsController
import de.westnordost.streetcomplete.data.osmnotes.edits.NotesWithEditsSource
import de.westnordost.streetcomplete.data.osmnotes.notequests.OsmNoteQuest
import de.westnordost.streetcomplete.data.osmnotes.notequests.OsmNoteQuestSource
import de.westnordost.streetcomplete.data.osmtracks.Trackpoint
import de.westnordost.streetcomplete.data.overlays.OverlayRegistry
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.quest.ExternalSourceQuestKey
import de.westnordost.streetcomplete.data.quest.OsmNoteQuestKey
import de.westnordost.streetcomplete.data.quest.OsmQuestKey
import de.westnordost.streetcomplete.data.quest.QuestKey
import de.westnordost.streetcomplete.data.quest.QuestType
import de.westnordost.streetcomplete.data.quest.QuestTypeRegistry
import de.westnordost.streetcomplete.data.quest.VisibleQuestsSource
import de.westnordost.streetcomplete.data.visiblequests.QuestTypeOrderSource
import de.westnordost.streetcomplete.data.visiblequests.QuestsHiddenController
import de.westnordost.streetcomplete.data.visiblequests.VisibleEditTypeController
import de.westnordost.streetcomplete.osm.level.levelsIntersect
import de.westnordost.streetcomplete.osm.level.parseLevelsOrNull
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.screens.main.bottom_sheet.QuestSaveInFlightRegistry
import de.westnordost.streetcomplete.screens.main.map.getIcon
import de.westnordost.streetcomplete.screens.main.map.getTitle
import de.westnordost.streetcomplete.util.logs.Log
import de.westnordost.streetcomplete.ui.common.quest.Marker
import de.westnordost.streetcomplete.util.ktx.async
import de.westnordost.streetcomplete.util.ktx.launch
import de.westnordost.streetcomplete.util.logs.Perf
import de.westnordost.streetcomplete.util.logs.PerfTrace
import de.westnordost.streetcomplete.util.logs.currentPerfTrace
import de.westnordost.streetcomplete.util.logs.withPerfTrace
import de.westnordost.streetcomplete.util.ktx.truncateTo6Decimals
import de.westnordost.streetcomplete.util.math.enclosingBoundingBox
import de.westnordost.streetcomplete.util.math.enlargedBy
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.DrawableResource

@Stable
abstract class MainBottomSheetViewModel : ViewModel() {
    abstract suspend fun getBottomSheet(selection: MainSheetSelection): ShownBottomSheet?
    abstract suspend fun getHighlightedMarkers(sheet: ShownBottomSheet): List<Marker>
    abstract suspend fun getNearbyQuests(sheet: ShownBottomSheet): NearbyQuests

    abstract fun hideQuest(questKey: QuestKey, tempHide: Boolean = false)

    abstract fun disableQuest(quest: QuestType)

    abstract fun isSurvey(geometry: ElementGeometry): Boolean

    abstract fun submitEdit(
        elementEditType: ElementEditType,
        geometry: ElementGeometry,
        elementEditAction: ElementEditAction,
        hasExtra: Boolean = false,
        key: QuestKey? = null,
        onResult: (Boolean) -> Unit = {},
    )

    /** When same-element chaining finds a successor after a successful answer, emits its selection. */
    abstract val chainedQuestSelection: SharedFlow<MainSheetSelection.Quest>

    /** User dismissed a quest or opened another sheet; drop any in-flight auto-open from [submitEdit]. */
    abstract fun cancelPendingChainedQuestOpen()

    abstract fun commentNote(
        note: Note,
        text: String?,
        imagePaths: List<String> = emptyList(),
        close: Boolean = false,
    )
    abstract fun createNote(
        position: LatLon,
        text: String,
        imagePaths: List<String> = emptyList(),
        trackpoints: List<Trackpoint>? = null,
        isGpx: Boolean = false,
    ): Deferred<Boolean>
}

@Stable
class MainBottomSheetViewModelImpl(
    private val mapDataSource: MapDataWithEditsSource,
    private val notesSource: NotesWithEditsSource,
    private val osmQuestSource: OsmQuestSource,
    private val osmNoteQuestSource: OsmNoteQuestSource,
    private val elementEditsController: ElementEditsController,
    private val noteEditsController: NoteEditsController,
    private val hiddenQuestsController: QuestsHiddenController,
    private val visibleEditTypeController: VisibleEditTypeController,
    private val surveyChecker: SurveyChecker,
    private val visibleQuestsSource: VisibleQuestsSource,
    private val overlayRegistry: OverlayRegistry,
    private val featureDictionary: Lazy<FeatureDictionary>,
    private val externalSource: ExternalSourceQuestController,
    private val questTypeRegistry: QuestTypeRegistry,
    private val questTypeOrderSource: QuestTypeOrderSource,
    private val prefs: Preferences,
) : MainBottomSheetViewModel() {
    override suspend fun getBottomSheet(selection: MainSheetSelection): ShownBottomSheet? =
        withContext(Dispatchers.IO) { load(selection) }

    private fun load(selection: MainSheetSelection): ShownBottomSheet? = when (selection) {
        is MainSheetSelection.Quest -> getQuestBottomSheet(selection)
        is MainSheetSelection.Overlay -> getOverlayBottomSheet(selection)
        is MainSheetSelection.CreateNote -> ShownBottomSheet.CreateOsmNote(selection.trackpoints)
        is MainSheetSelection.EditHistory -> null
        is MainSheetSelection.InsertNode -> ShownBottomSheet.InsertNode(selection.position)
        MainSheetSelection.PhotoTags -> ShownBottomSheet.PhotoTags
    }

    private val _chainedQuestSelection = MutableSharedFlow<MainSheetSelection.Quest>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val chainedQuestSelection: SharedFlow<MainSheetSelection.Quest> =
        _chainedQuestSelection.asSharedFlow()

    private val pendingChainedQuestOpen = PendingChainedQuestOpen()
    private val questSaveInFlight = QuestSaveInFlightRegistry()

    override fun cancelPendingChainedQuestOpen() {
        pendingChainedQuestOpen.cancel()
    }

    private fun getQuestBottomSheet(selection: MainSheetSelection.Quest): ShownBottomSheet? {
        val key = selection.key
        if (questSaveInFlight.isInFlight(key)) return null
        val trace = currentPerfTrace()
        return when (key) {
            is OsmQuestKey -> {
                trace?.set("kind", "osm")
                // VisibleQuestsSource serves dynamic quests from cache and falls back to the DB.
                val questStart = Perf.mark()
                val quest = visibleQuestsSource.get(key) as? OsmQuest
                trace?.addMs("questLookup", Perf.ms(questStart))
                if (quest == null) return null
                val elementStart = Perf.mark()
                val element = mapDataSource.get(key.elementType, key.elementId)
                trace?.addMs("elementLookup", Perf.ms(elementStart))
                if (element == null) return null
                val sheetStart = Perf.mark()
                val sheet = ShownBottomSheet.OsmQuest(quest, element)
                trace?.addMs("bottomSheet", Perf.ms(sheetStart))
                sheet
            }
            is OsmNoteQuestKey -> {
                if (visibleQuestsSource.get(key) == null) return null
                val quest = osmNoteQuestSource.get(key.noteId) ?: return null
                val note = notesSource.get(key.noteId) ?: return null
                ShownBottomSheet.OsmNoteQuest(quest, note)
            }
            is ExternalSourceQuestKey -> {
                if (visibleQuestsSource.get(key) == null) return null
                val quest = externalSource.get(key) ?: return null
                ShownBottomSheet.ExternalSourceQuest(quest)
            }
        }
    }

    private fun getOverlayBottomSheet(selection: MainSheetSelection.Overlay): ShownBottomSheet? {
        val overlay = overlayRegistry.getByName(selection.name) ?: return null
        val key = selection.elementKey
        return if (key == null) {
            ShownBottomSheet.Overlay(overlay, null, null)
        } else {
            val geometry = mapDataSource.getGeometry(key.type, key.id) ?: return null
            val note = getNoteForElementAt(geometry.center)
            if (note != null) {
                val quest = OsmNoteQuest(note.id, geometry.center)
                ShownBottomSheet.OsmNoteQuest(quest, note)
            } else {
                val element = mapDataSource.get(key.type, key.id) ?: return null
                ShownBottomSheet.Overlay(overlay, element, geometry)
            }
        }
    }

    override suspend fun getHighlightedMarkers(sheet: ShownBottomSheet): List<Marker> = withContext(Dispatchers.IO) {
        val (geometry, radius) = when (sheet) {
            is ShownBottomSheet.OsmQuest -> sheet.quest.geometry to sheet.quest.type.highlightedElementsRadius
            is ShownBottomSheet.ExternalSourceQuest -> sheet.quest.geometry to sheet.quest.type.highlightedElementsRadius
            else -> return@withContext emptyList()
        }
        val mapData = LazyMapDataWithGeometry(geometry.bounds.enlargedBy(radius), mapDataSource)
        // external source quests may be linked to an element, which is then the reference for level / layer
        val (reference, highlighted, hideOnDifferentLevel) = when (sheet) {
            is ShownBottomSheet.OsmQuest -> Triple(
                sheet.element,
                sheet.quest.type.getHighlightedElements(sheet.element, mapData),
                sheet.quest.type.hideHighlightedElementsOnDifferentLevel,
            )
            is ShownBottomSheet.ExternalSourceQuest -> Triple(
                sheet.quest.elementKey?.let { mapDataSource.get(it.type, it.id) },
                sheet.quest.type.getHighlightedElements { mapData },
                true,
            )
        }
        highlightedMarkers(
            highlighted = highlighted,
            reference = reference,
            hideOnDifferentLevel = hideOnDifferentLevel,
            getGeometry = { mapData.getGeometry(it.type, it.id) },
            getIcon = { getIcon(featureDictionary.value, it) },
            getTitle = { getTitle(it.tags) },
        )
    }

    override suspend fun getNearbyQuests(sheet: ShownBottomSheet): NearbyQuests {
        val quest = when (sheet) {
            is ShownBottomSheet.OsmQuest -> sheet.quest
            is ShownBottomSheet.ExternalSourceQuest -> sheet.quest
            is ShownBottomSheet.OsmNoteQuest -> sheet.quest
            else -> return NearbyQuests.EMPTY
        }
        return withContext(Dispatchers.IO) { findNearbyQuests(quest, prefs, visibleQuestsSource::getNearbyQuests) }
    }

    override fun hideQuest(questKey: QuestKey, tempHide: Boolean) {
        launch(Dispatchers.IO) {
            if (tempHide) hiddenQuestsController.tempHide(questKey)
            else hiddenQuestsController.hide(questKey)
        }
    }

    override fun disableQuest(quest: QuestType) {
        launch(Dispatchers.IO) {
            visibleEditTypeController.setVisibility(quest, false)
        }
    }

    override fun isSurvey(geometry: ElementGeometry): Boolean {
        // SCEE-mc: Intentionally disabled the off-site editing warning. Preserve this customization during upstream merges.
        return true
    }

    /**
     * Submits an edit. On success, when [Prefs.SHOW_NEXT_QUEST_IMMEDIATELY] is enabled, looks up
     * a same-element successor from already-updated visible quests (tiny bbox — no global
     * recompute) and emits it via [chainedQuestSelection]. Dismiss/close without a successful
     * save never reaches this path. Failed saves do not chain.
     */
    override fun submitEdit(
        elementEditType: ElementEditType,
        geometry: ElementGeometry,
        elementEditAction: ElementEditAction,
        hasExtra: Boolean,
        key: QuestKey?,
        onResult: (Boolean) -> Unit,
    ) {
        if (key != null && !questSaveInFlight.tryClaim(key)) {
            onResult(false)
            return
        }
        val saveId = pendingChainedQuestOpen.beginSave()
        launch(Dispatchers.IO) {
            val trace = PerfTrace("answer", Perf.nextId(), Perf.mark())
            val saved = try {
                withPerfTrace(trace) {
                    trace.set("quest", elementEditType.name)
                    val isNearUserLocation = surveyChecker.checkIsSurvey(geometry)
                    val source = if (hasExtra) "survey,extra" else "survey"
                    elementEditsController.add(elementEditType, geometry, source, elementEditAction, isNearUserLocation, key)
                }
                trace.set("pipeline", "visible-quests")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Local quest edit save failed", e)
                false
            } finally {
                trace.finish()
            }

            val showNextImmediately = prefs.getBoolean(Prefs.SHOW_NEXT_QUEST_IMMEDIATELY, true)
            val elementKey = elementKeyForImmediateSameElementQuest(
                elementEditType,
                elementEditAction,
                showNextImmediately,
            )
            val successor = if (elementKey != null) {
                immediateSameElementQuestSheet(
                    visibleQuestsSource.getAll(geometry.center.enclosingBoundingBox(0.5)),
                    elementKey,
                    questTypesInChainingOrder(questTypeRegistry, questTypeOrderSource),
                ) { type, id -> mapDataSource.get(type, id) }
            } else {
                null
            }

            try {
                if (
                    pendingChainedQuestOpen.shouldOpenSuccessor(saveId) &&
                    shouldAutoOpenSameElementQuestSuccessor(
                        elementKey,
                        hasSuccessor = successor != null,
                        showNextImmediately = showNextImmediately,
                        savedSuccessfully = saved,
                    )
                ) {
                    _chainedQuestSelection.tryEmit(MainSheetSelection.Quest(successor!!.quest.key))
                }
            } finally {
                pendingChainedQuestOpen.complete(saveId)
                questSaveInFlight.release(key)
                withContext(Dispatchers.Main) {
                    onResult(saved)
                }
            }
        }
    }

    private companion object {
        private const val TAG = "MainBottomSheetViewModel"
    }

    override fun commentNote(
        note: Note,
        text: String?,
        imagePaths: List<String>,
        close: Boolean,
    ) {
        launch(Dispatchers.IO) {
            val action = if (close) NoteEditAction.CLOSE else NoteEditAction.COMMENT
            noteEditsController.add(note.id, action, note.position, text, imagePaths)
        }
    }

    override fun createNote(
        position: LatLon,
        text: String,
        imagePaths: List<String>,
        trackpoints: List<Trackpoint>?,
        isGpx: Boolean,
    ): Deferred<Boolean> = async(Dispatchers.IO) {
        if (isGpx) {
            noteEditsController.saveGpxNote(position, text, imagePaths, trackpoints)
        } else {
            noteEditsController.add(0, NoteEditAction.CREATE, position, text, imagePaths, trackpoints, false)
            true
        }
    }

    private fun getNoteForElementAt(position: LatLon): Note? =
        notesSource
            .getAll(BoundingBox(position, position).enlargedBy(0.2))
            .filter { note ->
                note.position.truncateTo6Decimals() == position.truncateTo6Decimals() &&
                hiddenQuestsController.get(OsmNoteQuestKey(note.id)) == null
            }.firstOrNull()
}

/** The data necessary to show an element from the map clicked on in the bottom sheet */
sealed interface ShownBottomSheet {
    data class OsmQuest(
        val quest: de.westnordost.streetcomplete.data.osm.osmquests.OsmQuest,
        val element: Element,
    ) : ShownBottomSheet {
        override val position get() = quest.position
        override val geometry get() = quest.geometry
        override val icon get() = quest.type.icon
    }

    data class ExternalSourceQuest(
        val quest: de.westnordost.streetcomplete.data.externalsource.ExternalSourceQuest,
    ) : ShownBottomSheet {
        override val position get() = quest.position
        override val geometry get() = quest.geometry
        override val icon get() = quest.type.icon
    }

    data class OsmNoteQuest(
        val quest: de.westnordost.streetcomplete.data.osmnotes.notequests.OsmNoteQuest,
        val note: Note
    ) : ShownBottomSheet {
        override val position get() = quest.position
        override val geometry get() = quest.geometry
        override val icon get() = quest.type.icon
    }

    data class Overlay(
        val overlay: de.westnordost.streetcomplete.data.overlays.Overlay,
        val element: Element?,
        override val geometry: ElementGeometry?,
    ) : ShownBottomSheet {
        override val position get() = geometry?.center
        override val icon get() = overlay.icon
    }

    data class CreateOsmNote(
        val trackpoints: List<Trackpoint>?
    ) : ShownBottomSheet {
        override val position get() = null
        override val geometry get() = null
        override val icon get() = Res.drawable.quest_create_note
    }

    data class AddPoi(
        override val position: LatLon,
        val feature: Feature,
    ) : ShownBottomSheet {
        override val geometry get() = null
        override val icon get() = Res.drawable.ic_add_poi
    }

    data class InsertNode(
        override val position: LatLon,
    ) : ShownBottomSheet {
        override val geometry get() = null
        override val icon get() = Res.drawable.crosshair
    }

    data object PhotoTags : ShownBottomSheet {
        override val position get() = null
        override val geometry get() = null
        override val icon get() = Res.drawable.ic_add_photo_24
    }

    val position: LatLon?
    val geometry: ElementGeometry?
    val icon: DrawableResource
}
