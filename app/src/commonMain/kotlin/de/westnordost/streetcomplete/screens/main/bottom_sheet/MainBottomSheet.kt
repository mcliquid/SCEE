package de.westnordost.streetcomplete.screens.main.bottom_sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import de.westnordost.osmfeatures.Feature
import de.westnordost.streetcomplete.data.osm.edits.ElementEditAction
import de.westnordost.streetcomplete.data.osm.edits.ElementEditType
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.edits.addNodeEdit
import de.westnordost.streetcomplete.data.osm.edits.create.CreateNodeAction
import de.westnordost.streetcomplete.data.osm.edits.update_tags.createChanges
import de.westnordost.streetcomplete.data.osm.edits.create.createInsertNodeAction
import de.westnordost.streetcomplete.data.osm.edits.tagEdit
import de.westnordost.streetcomplete.quests.waterway_crossing.AddWaterwayCrossing
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.geometry.ElementPointGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osmnotes.Note
import de.westnordost.streetcomplete.data.osmtracks.Trackpoint
import de.westnordost.streetcomplete.data.quest.ExternalSourceQuestKey
import de.westnordost.streetcomplete.data.quest.OsmNoteQuestKey
import de.westnordost.streetcomplete.data.quest.OsmQuestKey
import de.westnordost.streetcomplete.data.quest.QuestKey
import de.westnordost.streetcomplete.data.quest.QuestType
import de.westnordost.streetcomplete.data.quest.QuestTypeRegistry
import de.westnordost.streetcomplete.quests.note_comments.AddNoteCommentForm
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.ui.common.ToastPopup
import de.westnordost.streetcomplete.screens.main.ShownBottomSheet
import de.westnordost.streetcomplete.screens.main.bottom_sheet.note.CreateNoteForm
import de.westnordost.streetcomplete.screens.main.bottom_sheet.overlay.OverlayFormContainer
import de.westnordost.streetcomplete.screens.main.bottom_sheet.quest.OsmQuestFormContainer
import de.westnordost.streetcomplete.ui.common.dialogs.ConfirmationDialog
import de.westnordost.streetcomplete.ui.common.dialogs.SurveyConfirmationDialog
import androidx.compose.material.Text
import de.westnordost.streetcomplete.ui.common.quest.LocalMapMarkersCallback
import de.westnordost.streetcomplete.ui.common.quest.LocalMapMetersPerDp
import de.westnordost.streetcomplete.ui.common.quest.MapClick
import de.westnordost.streetcomplete.ui.common.quest.MapOverlayContent
import de.westnordost.streetcomplete.ui.common.quest.Marker
import de.westnordost.streetcomplete.util.math.PositionOnWay
import de.westnordost.streetcomplete.util.math.VertexOfWay
import org.jetbrains.compose.resources.DrawableResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * Everything that happens in the bottom sheet displayed in the main screen happens here.
 *
 * It actually ought to be displayed at full size, because bottom sheets may have elements that
 * should be displayed above the actual bottom sheet form (such as a crosshairs, or the arrow when
 * moving a node). So, the actual sliding up/down of the bottom sheet(s) is handled by the forms
 * individually. */
@Composable
fun MainBottomSheet(
    onDismiss: () -> Unit,
    /** Closes the sheet and suppresses a pending same-element auto-open from an in-flight save. */
    onDismissByUser: () -> Unit,
    onCancelPendingChainedQuestOpen: () -> Unit,
    onSolved: (icon: DrawableResource, position: LatLon) -> Unit,
    onHideQuest: (QuestKey, tempHide: Boolean) -> Unit,
    onDisableQuest: (QuestType) -> Unit,
    isSurvey: (ElementGeometry) -> Boolean,
    onSubmitEdit: (
        ElementEditType,
        ElementGeometry,
        ElementEditAction,
        hasExtra: Boolean,
        key: QuestKey?,
        onResult: (Boolean) -> Unit,
    ) -> Unit,
    onCommentNote: (Note, String?, List<String>, close: Boolean) -> Unit,
    onCreateNote: (LatLon, String, List<String>, List<Trackpoint>?, isGpx: Boolean) -> Deferred<Boolean>,
    shownBottomSheet: ShownBottomSheet,
    mapRotation: Float,
    mapTilt: Float,
    mapPosition: LatLon,
    mapMetersPerDp: Double?,
    onSetMapMarkers: (Iterable<Marker>?) -> Unit,
    onSetMapOverlay: (MapOverlayContent?) -> Unit,
    onSetOverlayVisible: (Boolean) -> Unit = {},
    lastMapClick: MapClick?,
    userGps: LatLon? = null,
    userGpsTimeMs: Long? = null,
    onFocusMap: suspend (LatLon) -> Unit = {},
    onPhotoTagRetainMapPosition: () -> Unit = {},
    onPhotoTagFinalFocus: suspend (LatLon) -> Unit = onFocusMap,
    onPhotoTagAddressSearch: ((prefill: String, onPicked: (LatLon) -> Unit) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val questTypes: QuestTypeRegistry = koinInject()
    val koinCrossingType = remember(questTypes) { questTypes.filterIsInstance<AddWaterwayCrossing>().single() }
    var confirmEdit by remember { mutableStateOf<PendingEdit?>(null) }
    var questTypeToDisable by remember { mutableStateOf<QuestType?>(null) }
    var gpxNoteSaveFailed by remember { mutableStateOf(false) }
    var questEditSaveFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val editSubmission = remember(shownBottomSheet) { EditSubmission() }

    fun submitEditAfterLocalSave(
        type: ElementEditType,
        geometry: ElementGeometry,
        action: ElementEditAction,
        hasExtra: Boolean,
        key: QuestKey?,
        icon: DrawableResource,
        position: LatLon,
        onSaved: () -> Unit = {
            onSolved(icon, position)
            onDismiss()
        },
    ) {
        editSubmission.run {
            onSubmitEdit(type, geometry, action, hasExtra, key) { success ->
                if (success) {
                    onSaved()
                } else {
                    editSubmission.release()
                    questEditSaveFailed = true
                }
            }
        }
    }

    fun createNote(
        position: LatLon,
        text: String,
        images: List<String>,
        tracks: List<Trackpoint>?,
        isGpx: Boolean,
        onSaved: () -> Unit,
    ) {
        if (!isGpx) {
            onCreateNote(position, text, images, tracks, false)
            onSaved()
            return
        }
        scope.launch {
            val saved = try {
                onCreateNote(position, text, images, tracks, true).await()
            } catch (e: CancellationException) {
                throw e
            }
            if (saved) onSaved() else {
                editSubmission.release()
                gpxNoteSaveFailed = true
            }
        }
    }

    when (shownBottomSheet) {
        is ShownBottomSheet.CreateOsmNote -> {
            CreateNoteForm(
                onLeaveNote = { noteText, noteImagePaths, trackpoints, isGpx ->
                    createNote(mapPosition, noteText, noteImagePaths, trackpoints, isGpx) {
                        onSolved(Res.drawable.quest_create_note, mapPosition)
                        onDismiss()
                    }
                },
                onDismiss = onDismissByUser,
                trackpoints = shownBottomSheet.trackpoints,
                position = mapPosition,
                lastMapClick = lastMapClick,
                modifier = modifier,
            )
        }
        is ShownBottomSheet.OsmNoteQuest -> {
            AddNoteCommentForm(
                onDismiss = onDismissByUser,
                onCommentNote = { noteText, noteImagePaths, close ->
                    onCommentNote(
                        shownBottomSheet.note,
                        noteText,
                        noteImagePaths,
                        close,
                    )
                    onSolved(shownBottomSheet.quest.type.icon, shownBottomSheet.quest.position)
                    onDismiss()
                },
                onHideQuest = { tempHide ->
                    val key = OsmNoteQuestKey(shownBottomSheet.note.id)
                    onHideQuest(key, tempHide)
                    onDismiss()
                },
                quest = shownBottomSheet.quest,
                note = shownBottomSheet.note,
                lastMapClick = lastMapClick,
                modifier = modifier,
            )
        }
        is ShownBottomSheet.OsmQuest -> {
            OsmQuestFormContainer(
                onDismiss = onDismissByUser,
                onEdit = { action, isTagEdit, isEditInContextOf ->
                    val hasExtra = isEditInContextOf && !isTagEdit
                    if (SuppressSurveyConfirmation || isSurvey(shownBottomSheet.quest.geometry)) {
                        submitEditAfterLocalSave(
                            if (isTagEdit) tagEdit else shownBottomSheet.quest.type,
                            shownBottomSheet.quest.geometry,
                            action,
                            hasExtra,
                            shownBottomSheet.quest.key,
                            shownBottomSheet.quest.type.icon,
                            shownBottomSheet.quest.position,
                        )
                    } else {
                        confirmEdit = PendingEdit(
                            if (isTagEdit) tagEdit else shownBottomSheet.quest.type,
                            shownBottomSheet.quest.geometry,
                            action,
                            hasExtra,
                            shownBottomSheet.quest.key,
                            shownBottomSheet.quest.type.icon,
                            shownBottomSheet.quest.position,
                        )
                    }
                },
                onLeaveNote = { noteText, noteImagePaths, isGpx ->
                    editSubmission.run {
                        createNote(
                            shownBottomSheet.quest.geometry.center,
                            noteText,
                            noteImagePaths,
                            null,
                            isGpx,
                        ) {
                            onSolved(shownBottomSheet.quest.type.icon, shownBottomSheet.quest.position)
                            onDismiss()
                        }
                    }
                },
                onHideQuest = { tempHide ->
                    onHideQuest(shownBottomSheet.quest.key, tempHide)
                    onDismiss()
                },
                onDisableQuest = { questTypeToDisable = shownBottomSheet.quest.type },
                questType = shownBottomSheet.quest.type,
                element = shownBottomSheet.element,
                geometry = shownBottomSheet.quest.geometry,
                mapPosition = mapPosition,
                mapRotation = mapRotation,
                mapTilt = mapTilt,
                mapMetersPerDp = mapMetersPerDp,
                onSetMapMarkers = onSetMapMarkers,
                onSetMapOverlay = onSetMapOverlay,
                lastMapClick = lastMapClick,
                modifier = modifier,
            )
        }
        is ShownBottomSheet.ExternalSourceQuest -> {
            ExternalSourceQuestFormContainer(
                onDismiss = onDismissByUser,
                onEdit = { action ->
                    if (SuppressSurveyConfirmation || isSurvey(shownBottomSheet.quest.geometry)) {
                        submitEditAfterLocalSave(
                            shownBottomSheet.quest.type,
                            shownBottomSheet.quest.geometry,
                            action,
                            false,
                            shownBottomSheet.quest.key,
                            shownBottomSheet.quest.type.icon,
                            shownBottomSheet.quest.position,
                        )
                    } else {
                        confirmEdit = PendingEdit(
                            shownBottomSheet.quest.type,
                            shownBottomSheet.quest.geometry,
                            action,
                            false,
                            shownBottomSheet.quest.key,
                            shownBottomSheet.quest.type.icon,
                            shownBottomSheet.quest.position,
                        )
                    }
                },
                onLeaveNote = { noteText, noteImagePaths, isGpx ->
                    editSubmission.run {
                        createNote(
                            shownBottomSheet.quest.geometry.center,
                            noteText,
                            noteImagePaths,
                            null,
                            isGpx,
                        ) {
                            onSolved(shownBottomSheet.quest.type.icon, shownBottomSheet.quest.position)
                            onDismiss()
                        }
                    }
                },
                onHideQuest = { tempHide ->
                    val key = ExternalSourceQuestKey(shownBottomSheet.quest.id, shownBottomSheet.quest.source)
                    onHideQuest(key, tempHide)
                    onDismiss()
                },
                onDisableQuest = { questTypeToDisable = shownBottomSheet.quest.type },
                quest = shownBottomSheet.quest,
                mapPosition = mapPosition,
                mapRotation = mapRotation,
                mapTilt = mapTilt,
                mapMetersPerDp = mapMetersPerDp,
                onSetMapMarkers = { onSetMapMarkers(it) },
                modifier = modifier,
            )
        }
        is ShownBottomSheet.Overlay -> {
            OverlayFormContainer(
                onDismiss = onDismissByUser,
                onEdit = { action, isTagEdit, isEditInContextOf ->
                    val geometry = shownBottomSheet.geometry ?: ElementPointGeometry(mapPosition)
                    val hasExtra = isEditInContextOf && !isTagEdit

                    if (SuppressSurveyConfirmation || isSurvey(geometry)) {
                        submitEditAfterLocalSave(
                            if (isTagEdit) tagEdit else shownBottomSheet.overlay,
                            geometry,
                            action,
                            hasExtra,
                            null,
                            shownBottomSheet.overlay.icon,
                            geometry.center,
                        )
                    } else {
                        confirmEdit = PendingEdit(
                            if (isTagEdit) tagEdit else shownBottomSheet.overlay,
                            geometry,
                            action,
                            hasExtra,
                            null,
                            shownBottomSheet.overlay.icon,
                            geometry.center,
                        )
                    }
                },
                onLeaveNote = { noteText, noteImagePaths, isGpx ->
                    val center = shownBottomSheet.geometry?.center ?: mapPosition
                    editSubmission.run {
                        createNote(
                            center,
                            noteText,
                            noteImagePaths,
                            null,
                            isGpx,
                        ) {
                            onSolved(shownBottomSheet.overlay.icon, center)
                            onDismiss()
                        }
                    }
                },
                onSetOverlayVisible = onSetOverlayVisible,
                overlay = shownBottomSheet.overlay,
                element = shownBottomSheet.element,
                geometry = shownBottomSheet.geometry,
                mapRotation = mapRotation,
                mapTilt = mapTilt,
                mapPosition = mapPosition,
                mapMetersPerDp = mapMetersPerDp,
                onSetMapMarkers = onSetMapMarkers,
                onSetMapOverlay = onSetMapOverlay,
                lastMapClick = lastMapClick,
                modifier = modifier,
            )
        }
        is ShownBottomSheet.AddPoi -> {
            AddPoiForm(
                feature = shownBottomSheet.feature,
                position = mapPosition,
                onAdd = { node ->
                    submitEditAfterLocalSave(
                        addNodeEdit,
                        ElementPointGeometry(node.position),
                        CreateNodeAction(node.position, node.tags),
                        false,
                        null,
                        addNodeEdit.icon,
                        node.position,
                    )
                },
                onDismiss = onDismissByUser,
                onSetMapMarkers = { onSetMapMarkers(it) },
            )
        }
        ShownBottomSheet.PhotoTags -> {
            val countryInfo = de.westnordost.streetcomplete.data.meta.rememberCountryInfo(mapPosition)
            if (countryInfo != null) {
                val mapData: MapDataWithEditsSource = koinInject()
                var mapMarkers by remember { mutableStateOf<Iterable<Marker>?>(null) }
                LaunchedEffect(mapMarkers) { onSetMapMarkers(mapMarkers) }
                de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagForm(
                    host = de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagHost.MapSurvey(
                        gps = { userGps },
                        gpsTimeMs = { userGpsTimeMs },
                        mapCenter = { mapPosition },
                        onFocusMap = { pos -> scope.launch { onFocusMap(pos) } },
                        onFocusMapAwait = onPhotoTagFinalFocus,
                        onRetainMapPositionOnClose = onPhotoTagRetainMapPosition,
                        lastMapClick = { lastMapClick },
                        onSetMapMarkers = { mapMarkers = it },
                        onSubmitExisting = { element, mergedTags, onBranchSaved ->
                            val action = de.westnordost.streetcomplete.data.osm.edits.update_tags.updateElementTagsActionOrNull(
                                element,
                                mergedTags.createChanges(element.tags).create(),
                            )
                            if (action != null) {
                                val geom = mapData.getGeometry(element.type, element.id) ?: ElementPointGeometry(mapPosition)
                                submitEditAfterLocalSave(
                                    tagEdit,
                                    geom,
                                    action,
                                    false,
                                    null,
                                    tagEdit.icon,
                                    geom.center,
                                    onSaved = {
                                        onSolved(tagEdit.icon, geom.center)
                                        editSubmission.release()
                                        onBranchSaved()
                                    },
                                )
                            }
                        },
                        onSubmitNew = { action, onBranchSaved ->
                            val pin = action.position
                            submitEditAfterLocalSave(
                                addNodeEdit,
                                ElementPointGeometry(pin),
                                action,
                                false,
                                null,
                                addNodeEdit.icon,
                                pin,
                                onSaved = {
                                    onSolved(addNodeEdit.icon, pin)
                                    editSubmission.release()
                                    onBranchSaved()
                                },
                            )
                        },
                    ),
                    countryInfo = countryInfo,
                    onDismiss = onDismissByUser,
                    onRequestAddressSearch = onPhotoTagAddressSearch,
                )
            }
        }
        is ShownBottomSheet.InsertNode -> {
            var selected by remember { mutableStateOf<Pair<Feature, PositionOnWay>?>(null) }
            if (selected == null) {
                CompositionLocalProvider(
                    LocalMapMetersPerDp provides mapMetersPerDp,
                    LocalMapMarkersCallback provides { onSetMapMarkers(it) },
                ) {
                    InsertNodeForm(
                        shownBottomSheet.position,
                        onDismissByUser,
                        highlightGeometries = { geometries ->
                            onSetMapMarkers(geometries.map { Marker(it) })
                        },
                        onSelectFeature = { f, p -> selected = f to p },
                        mapPosition = mapPosition,
                        onCrossingEdit = { action, position ->
                            val editType = koinCrossingType
                            submitEditAfterLocalSave(
                                editType,
                                ElementPointGeometry(position),
                                action,
                                false,
                                null,
                                editType.icon,
                                position,
                            )
                        },
                    )
                }
            } else {
                val mapDataSource: MapDataWithEditsSource = koinInject()
                val (feature, positionOnWay) = selected!!
                // the existing vertex exactly as it is shown in the tag editor; the edit stores only
                // the diff to it (see createInsertNodeAction)
                val shownVertex = remember(positionOnWay) {
                    (positionOnWay as? VertexOfWay)?.let { mapDataSource.getNode(it.nodeId) }
                }
                val presetConflicts = remember(shownVertex, feature) {
                    shownVertex?.let { getPresetTagConflicts(it.tags, feature.addTags) }.orEmpty()
                }
                var replaceConflicting by remember(shownVertex, feature) { mutableStateOf<Boolean?>(null) }
                if (presetConflicts.isNotEmpty() && replaceConflicting == null) {
                    InsertNodePresetConflictDialog(
                        conflicts = presetConflicts,
                        onKeepExisting = { if (replaceConflicting == null) replaceConflicting = false },
                        onReplace = { replaceConflicting = true },
                    )
                } else if (positionOnWay is VertexOfWay && shownVertex == null) {
                    // vertex vanished in the meantime: nothing to edit
                    LaunchedEffect(Unit) { onDismiss() }
                } else AddPoiForm(
                    feature = feature,
                    position = positionOnWay.position,
                    existingVertex = shownVertex,
                    existingVertexInitialTags = shownVertex?.let {
                        getInitialTagsForExistingVertex(it.tags, feature.addTags, replaceConflicting == true)
                    },
                    onAdd = { element ->
                        val action = createInsertNodeAction(positionOnWay, shownVertex, element.tags) { nodeId ->
                            mapDataSource.getWaysForNode(nodeId).map { it.id }
                        }
                        if (action != null) {
                            submitEditAfterLocalSave(
                                addNodeEdit,
                                ElementPointGeometry(element.position),
                                action,
                                false,
                                null,
                                addNodeEdit.icon,
                                element.position,
                            )
                        } else {
                            onDismiss()
                        }
                    },
                    onDismiss = onDismissByUser,
                    onSetMapMarkers = { onSetMapMarkers(it) },
                    showPin = false
                )
            }
        }
    }

    confirmEdit?.let { pendingEdit ->
        SurveyConfirmationDialog(
            onDismissRequest = {
                onCancelPendingChainedQuestOpen()
                confirmEdit = null
            },
            onConfirmed = { dontShowAgain ->
                SuppressSurveyConfirmation = dontShowAgain
                confirmEdit = null
                submitEditAfterLocalSave(
                    pendingEdit.elementEditType,
                    pendingEdit.geometry,
                    pendingEdit.elementEditAction,
                    pendingEdit.hasExtra,
                    pendingEdit.key,
                    pendingEdit.solvedIcon,
                    pendingEdit.solvedPosition,
                )
            },
        )
    }

    questTypeToDisable?.let { questType ->
        ConfirmationDialog(
            onDismissRequest = { questTypeToDisable = null },
            onConfirmed = {
                onDisableQuest(questType)
                onDismiss()
                questTypeToDisable = null
            },
            title = { Text(stringResource(Res.string.quest_disable_confirmation_title)) },
            confirmButtonText = stringResource(Res.string.quest_generic_confirmation_yes)
        )
    }

    if (gpxNoteSaveFailed) {
        ToastPopup(
            onDismissRequest = { gpxNoteSaveFailed = false },
            text = stringResource(Res.string.toast_gpx_note_not_saved),
        )
    }

    if (questEditSaveFailed) {
        ToastPopup(
            onDismissRequest = { questEditSaveFailed = false },
            text = stringResource(Res.string.toast_quest_edit_not_saved),
        )
    }
}

private data class PendingEdit(
    val elementEditType: ElementEditType,
    val geometry: ElementGeometry,
    val elementEditAction: ElementEditAction,
    val hasExtra: Boolean = false,
    val key: QuestKey? = null,
    val solvedIcon: DrawableResource,
    val solvedPosition: LatLon,
)

private var SuppressSurveyConfirmation = false
