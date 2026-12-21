package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Button
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.edits.create.CreateNodeAction
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.mapdata.ElementType
import de.westnordost.streetcomplete.data.osm.mapdata.Node
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.ElementKey
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagProposalEngine
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagResponse
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetLoadState
import de.westnordost.streetcomplete.data.poi_photo_ai.nearestPhotoTagPlaceAt
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagDownloadBbox
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagMatchHintsFromTags
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagMayStartNewPoiPlacement
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagSkipNewPoiPlacement
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagNewPinSaveAllowed
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagPlacementAnchor
import de.westnordost.streetcomplete.data.poi_photo_ai.mergePhotoTagReviewOnto
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagOsElementTagsStale
import de.westnordost.streetcomplete.data.poi_photo_ai.rebasePhotoTagDraftAfterOsUpdate
import de.westnordost.streetcomplete.data.poi_photo_ai.reviewPhotoTags
import de.westnordost.streetcomplete.data.osm.geometry.ElementPointGeometry
import de.westnordost.streetcomplete.ui.common.quest.MapClick
import de.westnordost.streetcomplete.ui.common.quest.Marker
import de.westnordost.streetcomplete.resources.poi_photo_ai_anchor_pin
import de.westnordost.streetcomplete.resources.poi_photo_ai_placement_pin
import de.westnordost.streetcomplete.util.math.distanceTo
import de.westnordost.streetcomplete.resources.poi_photo_ai_placement_rejected
import de.westnordost.streetcomplete.resources.poi_photo_ai_stale_tags
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.poi_photo_ai_poi_pick
import de.westnordost.streetcomplete.resources.poi_photo_ai_screen_title
import de.westnordost.streetcomplete.screens.main.bottom_sheet.EditTagsForm
import de.westnordost.streetcomplete.screens.settings.PhotoTagAiImagePickerType
import de.westnordost.streetcomplete.ui.common.NonPredictiveBackHandler
import de.westnordost.streetcomplete.ui.common.bottom_sheet.BottomSheetFormScaffold
import de.westnordost.streetcomplete.ui.common.FloatingOkButton
import io.github.vinceglb.filekit.dialogs.openFilePicker
import de.westnordost.streetcomplete.ui.common.dialogs.ConfirmDiscardDialog
import de.westnordost.streetcomplete.ui.common.dialogs.ConfirmationDialog
import de.westnordost.streetcomplete.resources.confirmation_discard_positive
import de.westnordost.streetcomplete.resources.poi_photo_ai_abort_analysis_message
import de.westnordost.streetcomplete.resources.poi_photo_ai_abort_analysis_title
import de.westnordost.streetcomplete.resources.short_no_answer_on_button
import de.westnordost.streetcomplete.ui.util.photo.rememberHasCamera
import de.westnordost.streetcomplete.ui.util.photo.rememberTakePhotoLauncher
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.cacheDir
import io.github.vinceglb.filekit.path
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

internal enum class PhotoTagPhotoBackAction { LeaveScreen, EndSession }

internal fun photoTagPhotoBackAction(busy: Boolean) =
    if (busy) PhotoTagPhotoBackAction.LeaveScreen else PhotoTagPhotoBackAction.EndSession

internal fun photoTagBackStep(step: PhotoTagFlowStep, host: PhotoTagHost): PhotoTagFlowStep = when (step) {
    PhotoTagFlowStep.Photo -> PhotoTagFlowStep.Photo
    PhotoTagFlowStep.PickBusiness -> PhotoTagFlowStep.Photo
    PhotoTagFlowStep.Target -> PhotoTagFlowStep.Photo
    PhotoTagFlowStep.Review -> when (host) {
        is PhotoTagHost.MapSurvey -> PhotoTagFlowStep.Target
        else -> PhotoTagFlowStep.Photo
    }
    PhotoTagFlowStep.EditTags -> PhotoTagFlowStep.Review
}

sealed interface PhotoTagHost {
    val ownerId: String

    data class MapSurvey(
        val gps: () -> LatLon?,
        val mapCenter: () -> LatLon,
        val gpsTimeMs: () -> Long? = { null },
        val onFocusMap: (LatLon) -> Unit,
        val onFocusMapAwait: suspend (LatLon) -> Unit = {},
        val onRetainMapPositionOnClose: () -> Unit = {},
        val onSetMapMarkers: (Iterable<Marker>?) -> Unit = {},
        val lastMapClick: () -> MapClick? = { null },
        val onSubmitExisting: (Element, Map<String, String>, () -> Unit) -> Unit,
        val onSubmitNew: (CreateNodeAction, () -> Unit) -> Unit,
    ) : PhotoTagHost {
        override val ownerId = "map"

        internal suspend fun closeAfterSave(focus: LatLon?, dismiss: () -> Unit) {
            focus?.let { onFocusMapAwait(it) }
            onRetainMapPositionOnClose()
            dismiss()
        }
    }

    data class Places(
        val element: Element?,
        val baseTags: () -> Map<String, String>,
        val defaultPin: LatLon?,
        val onApplyTags: (reviewBase: Map<String, String>, result: Map<String, String>) -> Unit,
    ) : PhotoTagHost {
        override val ownerId = when (element) {
            null -> "place:new"
            else -> "place:${element.type}/${element.id}"
        }
    }

    data class Editor(
        val element: Element,
        val baseTags: () -> Map<String, String>,
        val onApplyTags: (reviewBase: Map<String, String>, result: Map<String, String>) -> Unit,
        val onRebaseForOsUpdate: (snapshot: Map<String, String>, fresh: Map<String, String>) -> Unit = { _, _ -> },
    ) : PhotoTagHost {
        override val ownerId = "editor:${element.type}/${element.id}"

        internal fun applyReviewedTags(result: Map<String, String>, saveExisting: () -> Unit) {
            if (element.id == 0L) onApplyTags(emptyMap(), result) else saveExisting()
        }
    }
}

@Composable
fun PhotoTagForm(
    host: PhotoTagHost,
    countryInfo: CountryInfo,
    onDismiss: () -> Unit,
    onRequestAddressSearch: ((prefill: String, onPicked: (LatLon) -> Unit) -> Unit)? = null,
) {
    val viewModel: PhotoTagSessionViewModel = koinViewModel()
    var sessionHolder by remember(host.ownerId) { mutableStateOf<PhotoTagSession?>(null) }
    var needsAbortToOpen by remember(host.ownerId) { mutableStateOf(false) }
    LaunchedEffect(host.ownerId) {
        when (val open = viewModel.tryOpen(host.ownerId)) {
            is PhotoTagOpenResult.Ready -> {
                sessionHolder = open.session
                needsAbortToOpen = false
            }
            PhotoTagOpenResult.NeedsAbortConfirm -> {
                sessionHolder = null
                needsAbortToOpen = true
            }
        }
    }
    val activeSession = sessionHolder ?: run {
        if (needsAbortToOpen) {
            var abortConfirmed by remember(host.ownerId) { mutableStateOf(false) }
            ConfirmationDialog(
                onDismissRequest = {
                    needsAbortToOpen = false
                    if (!abortConfirmed) onDismiss()
                    abortConfirmed = false
                },
                onConfirmed = {
                    abortConfirmed = true
                    needsAbortToOpen = false
                    sessionHolder = viewModel.open(host.ownerId)
                },
                title = { Text(stringResource(Res.string.poi_photo_ai_abort_analysis_title)) },
                text = { Text(stringResource(Res.string.poi_photo_ai_abort_analysis_message)) },
                confirmButtonText = stringResource(Res.string.confirmation_discard_positive),
                cancelButtonText = stringResource(Res.string.short_no_answer_on_button),
            )
        }
        return
    }
    val session = activeSession
    val engine: PhotoTagProposalEngine = koinInject()
    val featureDictionary: FeatureDictionary = koinInject()
    val mapData: MapDataWithEditsSource = koinInject()
    val canAnalyze = viewModel.selectedModelId() != null
    val scope = rememberCoroutineScope()
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmAbortAnalysis by remember { mutableStateOf<(() -> Unit)?>(null) }
    var editTagsDraft by remember { mutableStateOf<Map<String, String>?>(null) }
    var staleTagsMessage by remember { mutableStateOf(false) }
    val hasCamera = rememberHasCamera()
    var triedCamera by remember { mutableStateOf(false) }

    fun closeFlow() {
        viewModel.end()
        onDismiss()
    }

    fun handleBack() {
        when (session.step) {
            PhotoTagFlowStep.Photo -> when (photoTagPhotoBackAction(session.analysis.busy)) {
                PhotoTagPhotoBackAction.LeaveScreen -> onDismiss()
                PhotoTagPhotoBackAction.EndSession -> closeFlow()
            }
            PhotoTagFlowStep.EditTags -> {
                editTagsDraft = null
                session.step = PhotoTagFlowStep.Review
            }
            else -> session.step = photoTagBackStep(session.step, host)
        }
    }

    NonPredictiveBackHandler(isBackEnabled = true, onBackCompleted = ::handleBack)

    fun select(file: PlatformFile, fromCamera: Boolean = false) {
        if (session.analysis.busy) {
            confirmAbortAnalysis = { session.selectPhoto(file, fromCamera) }
        } else {
            session.selectPhoto(file, fromCamera)
        }
    }

    val takePhoto = rememberTakePhotoLauncher { file ->
        if (file != null) select(file, fromCamera = true) else session.cancelCapture()
    }

    fun launchCamera() {
        try {
            takePhoto(session.startCapture(File(FileKit.cacheDir.path)))
        } catch (_: Exception) {
            session.cancelCapture()
        }
    }

    LaunchedEffect(hasCamera) {
        if (triedCamera || !hasCamera || session.hasPendingCapture || session.analysis.hasPhoto()) return@LaunchedEffect
        triedCamera = true
        launchCamera()
    }

    fun advanceAfterApi(response: PhotoTagResponse) {
        session.poiIndex = response.pois.indices.firstOrNull { !session.entry(it).saved } ?: return
        session.step = when (host) {
            is PhotoTagHost.MapSurvey -> PhotoTagFlowStep.Target
            else -> PhotoTagFlowStep.Review
        }
    }

    fun runAnalyzeOrShow() {
        val path = session.analysis.selectedFile?.path
        if (session.responseMatchesCurrent(path) && session.response != null) {
            advanceAfterApi(session.response!!)
            return
        }
        viewModel.runAnalyze(session, countryInfo) {
            session.response?.let { advanceAfterApi(it) }
        }
    }

    fun poiTags(index: Int) =
        session.response?.pois?.getOrNull(index)?.tags?.associate { it.key to it.value }.orEmpty()

    fun resolveTarget(): Pair<Element?, LatLon?> {
        val entry = session.entry(session.poiIndex.coerceAtLeast(0))
        val key = if (entry.targetKeyType != null && entry.targetKeyId != null) {
            ElementKey(ElementType.valueOf(entry.targetKeyType!!), entry.targetKeyId!!)
        } else null
        val element = key?.let { mapData.get(it.type, it.id) }
        val pin = if (entry.newPinLat != null && entry.newPinLon != null) LatLon(entry.newPinLat!!, entry.newPinLon!!) else null
        return element to pin
    }

    fun persistTarget(choice: PhotoTagTargetChoice) {
        val idx = session.poiIndex.coerceAtLeast(0)
        val e = session.entry(idx)
        val keptChoices = e.choices
        session.entries[idx] = when (choice) {
            is PhotoTagTargetChoice.Existing -> {
                val el = mapData.get(choice.key.type, choice.key.id)
                e.copy(
                    targetKeyType = choice.key.type.name,
                    targetKeyId = choice.key.id,
                    newPinLat = choice.pin?.latitude,
                    newPinLon = choice.pin?.longitude,
                    reviewBaseTags = el?.tags ?: emptyMap(),
                    replace = null,
                    choices = keptChoices,
                    targetResolved = true,
                )
            }
            is PhotoTagTargetChoice.New -> {
                if (host is PhotoTagHost.MapSurvey) {
                    if (!photoTagNewPinSaveAllowed(choice.pin, session.placementAnchor(idx))) {
                        session.placementRejectRes = Res.string.poi_photo_ai_placement_rejected
                        return
                    }
                }
                session.placementRejectRes = null
                e.copy(
                    targetKeyType = null,
                    targetKeyId = null,
                    newPinLat = choice.pin.latitude,
                    newPinLon = choice.pin.longitude,
                    reviewBaseTags = emptyMap(),
                    replace = null,
                    choices = keptChoices,
                    targetResolved = true,
                )
            }
        }
        session.pendingNewPlacement.remove(idx)
        session.step = PhotoTagFlowStep.Review
    }

    fun advanceAfterBranchSave(savedMapFocus: LatLon?) {
        val resp = session.response ?: run { closeFlow(); return }
        val next = resp.pois.indices.firstOrNull { i -> !session.entry(i).saved }
        if (next != null) {
            photoTagActivateBranchForTarget(session, next)
        } else {
            val mapHost = host as PhotoTagHost.MapSurvey
            scope.launch { mapHost.closeAfterSave(savedMapFocus, ::closeFlow) }
        }
    }

    val flowTitle: @Composable () -> Unit = {
        Text(stringResource(Res.string.poi_photo_ai_screen_title))
    }

    (host as? PhotoTagHost.MapSurvey)?.let { mapSurveyHost ->
        val mapFocusBranch = session.poiIndex
        val mapFocusEpoch = session.branchMapFocusEpoch[mapFocusBranch]
        val mapFocusAnchor = session.targetResults[mapFocusBranch]?.anchor?.position
        val mapFocusEntryKey = session.entry(mapFocusBranch).targetKeyId
        LaunchedEffect(
            mapFocusBranch,
            mapFocusEpoch,
            mapFocusAnchor,
            mapFocusEntryKey,
            session.entry(mapFocusBranch).targetResolved,
        ) {
            if (session.poiIndex != mapFocusBranch) return@LaunchedEffect
            if (session.step != PhotoTagFlowStep.Target && session.step != PhotoTagFlowStep.Review) return@LaunchedEffect
            if (session.step == PhotoTagFlowStep.Target && session.pendingNewPlacement.containsKey(mapFocusBranch)) {
                return@LaunchedEffect
            }
            val focus = photoTagResolveBranchMapFocus(session, mapFocusBranch) { key ->
                mapData.getGeometry(key.type, key.id)?.center
            } ?: return@LaunchedEffect
            session.focusedAnchors[mapFocusBranch] = focus
            mapSurveyHost.onFocusMap(focus)
        }
    }

    when (session.step) {
        PhotoTagFlowStep.Photo -> {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colors.background)) {
                PhotoPrepareScreen(
                    session = session.analysis,
                    rotationQuarterTurns = session.rotation,
                    crop = session.crop,
                    onRotationChange = session::changeRotation,
                    onCropChange = session::changeCrop,
                    onTakePhoto = if (hasCamera) ::launchCamera else null,
                    onPickGallery = {
                        scope.launch {
                            try {
                                FileKit.openFilePicker(PhotoTagAiImagePickerType)?.let { select(it) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) { }
                        }
                    },
                    onAnalyze = ::runAnalyzeOrShow,
                    canAnalyze = canAnalyze,
                    hasCachedResult = session.responseMatchesCurrent(session.analysis.selectedFile?.path),
                    analyzeErrorRes = session.errorRes,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        PhotoTagFlowStep.PickBusiness -> {
            LaunchedEffect(Unit) {
                session.poiIndex = 0
                if (host is PhotoTagHost.MapSurvey) {
                    photoTagRequestBranchMapFocus(session, 0)
                }
                session.step = if (host is PhotoTagHost.MapSurvey) PhotoTagFlowStep.Target else PhotoTagFlowStep.Review
            }
        }
        PhotoTagFlowStep.Target -> {
            val mapHost = host as? PhotoTagHost.MapSurvey
            if (mapHost == null) {
                LaunchedEffect(Unit) { session.step = PhotoTagFlowStep.Review }
            } else {
            val idx = session.poiIndex.coerceAtLeast(0)
            val tags = poiTags(idx)
            val hints = photoTagMatchHintsFromTags(tags)
            val searchCenter = photoTagResolveSearchCenter(
                session, idx, mapHost.gps(), mapHost.mapCenter(), tags, mapHost.gpsTimeMs(),
            )
            val resolveKey = listOf(idx, tags, session.searchBiasCenter[idx], searchCenter)
            LaunchedEffect(resolveKey) {
                if (session.poiIndex != idx) return@LaunchedEffect
                viewModel.resolveTargetState(
                    session,
                    idx,
                    tags,
                    gps = mapHost.gps(),
                    mapCenter = searchCenter,
                    gpsTimeMs = mapHost.gpsTimeMs(),
                    photonLanguage = countryInfo.languageTag ?: "de",
                    force = session.searchBiasCenter.containsKey(idx),
                )
            }
            val targetResult = session.targetResults[idx]
            val resolving = session.targetResolving[idx] == true
            val loadState = when {
                resolving -> PhotoTagTargetLoadState.LoadingTiles
                targetResult != null -> targetResult.loadState
                else -> PhotoTagTargetLoadState.LoadingTiles
            }
            val candidates = targetResult?.candidates.orEmpty()
            val placementPin = session.pendingNewPlacement[idx]
            val placementActive = placementPin != null
            val placementPinLabel = stringResource(Res.string.poi_photo_ai_placement_pin)
            val anchorPinLabel = stringResource(Res.string.poi_photo_ai_anchor_pin)
            val placementRejectText = session.placementRejectRes?.let { stringResource(it) }
            val recognizedName = tags["name"]?.takeIf { it.isNotBlank() }
                ?: session.response?.pois?.getOrNull(idx)?.business.orEmpty()
            val recognizedAddress = photoTagCompactAddress(tags)
            LaunchedEffect(targetResult, candidates, placementPin, placementPinLabel, anchorPinLabel) {
                val markers = candidates.map { Marker(ElementPointGeometry(it.position), title = it.label) }.toMutableList()
                val anchorPos = photoTagPlacementAnchor(targetResult)
                if (anchorPos != null) {
                    val pinCoversAnchor = placementPin?.let { it.distanceTo(anchorPos) < 2.0 } == true
                    if (placementPin != null && pinCoversAnchor) {
                        markers += Marker(ElementPointGeometry(placementPin), title = placementPinLabel)
                    } else {
                        if (placementPin != null) {
                            markers += Marker(ElementPointGeometry(placementPin), title = placementPinLabel)
                        }
                        markers += Marker(ElementPointGeometry(anchorPos), title = anchorPinLabel)
                    }
                } else {
                    placementPin?.let { markers += Marker(ElementPointGeometry(it), title = placementPinLabel) }
                }
                mapHost.onSetMapMarkers(markers.ifEmpty { null })
            }
            DisposableEffect(Unit) { onDispose { mapHost.onSetMapMarkers(null) } }
            LaunchedEffect(idx, mapHost.lastMapClick(), session.step, placementActive) {
                val click = mapHost.lastMapClick() ?: return@LaunchedEffect
                if (session.step != PhotoTagFlowStep.Target) return@LaunchedEffect
                if (placementActive) {
                    session.movePlacement(idx, click.timestamp, click.position)
                    return@LaunchedEffect
                }
                if (loadState != PhotoTagTargetLoadState.Ready) return@LaunchedEffect
                if (!photoTagShouldConsumeMapClick(click.timestamp, session.consumedMapClickMs)) return@LaunchedEffect
                val anchor = targetResult?.anchor?.position ?: mapHost.mapCenter()
                val data = mapData.getMapDataWithGeometry(photoTagDownloadBbox(anchor))
                val elements = data.mapNotNull { el ->
                    val pos = data.getGeometry(el.type, el.id)?.center ?: return@mapNotNull null
                    el to pos
                }
                val key = nearestPhotoTagPlaceAt(elements, click.position, click.clickAreaSizeInMeters) ?: return@LaunchedEffect
                session.consumedMapClickMs = click.timestamp
                val pos = data.getGeometry(key.type, key.id)?.center
                persistTarget(PhotoTagTargetChoice.Existing(key, pos))
            }
            LaunchedEffect(targetResult?.autoTarget, session.entry(idx).targetResolved, idx) {
                if (session.poiIndex != idx) return@LaunchedEffect
                val auto = targetResult?.autoTarget ?: return@LaunchedEffect
                if (session.entry(idx).targetResolved) return@LaunchedEffect
                if (loadState != PhotoTagTargetLoadState.Ready) return@LaunchedEffect
                persistTarget(PhotoTagTargetChoice.Existing(auto.key, auto.position))
            }
            val multiBranch = (session.response?.pois?.size ?: 0) > 1
            val branchNote: (@Composable () -> Unit)? = if (multiBranch) {
                {
                    PhotoTagBranchTabs(
                        pois = session.response?.pois,
                        selectedIndex = idx,
                        saved = { session.entry(it).saved },
                        onSelect = { photoTagSelectBranch(session, it, mapSurvey = true) },
                    )
                }
            } else {
                null
            }
            val canCreateNew = photoTagMayStartNewPoiPlacement(loadState, targetResult?.anchor)
            BottomSheetFormScaffold(
                onDismissRequest = { confirmDiscard = true },
                header = flowTitle,
                note = branchNote,
                content = {
                PhotoTagTargetSheet(
                    summary = recognizedName,
                    recognizedAddress = recognizedAddress,
                    candidates = candidates,
                    loadState = loadState,
                    showAddressSearch = onRequestAddressSearch != null && (hints.addrCity != null || loadState == PhotoTagTargetLoadState.NeedsPhoton),
                    canCreateNew = canCreateNew,
                    placementActive = placementActive,
                    onConfirmPlacement = {
                        val pin = session.pendingNewPlacement[idx] ?: return@PhotoTagTargetSheet
                        persistTarget(PhotoTagTargetChoice.New(pin))
                    },
                    onSelectCandidate = { c ->
                        session.pendingNewPlacement.remove(idx)
                        val el = viewModel.element(c.key)
                        if (el != null) persistTarget(PhotoTagTargetChoice.Existing(c.key, c.position))
                    },
                    onCreateNew = {
                        val pin = targetResult?.newPoiPin ?: return@PhotoTagTargetSheet
                        session.placementRejectRes = null
                        if (photoTagSkipNewPoiPlacement(targetResult)) {
                            persistTarget(PhotoTagTargetChoice.New(pin))
                        } else {
                            session.startPlacement(idx, pin, mapHost.lastMapClick()?.timestamp)
                            mapHost.onFocusMap(pin)
                        }
                    },
                    onSearchAddress = {
                        onRequestAddressSearch?.invoke(
                            listOfNotNull(hints.addrStreet, hints.addrHousenumber, hints.addrPostcode, hints.addrCity)
                                .joinToString(", ")
                                .ifBlank { hints.name.orEmpty() },
                        ) { picked ->
                            session.searchBiasCenter[idx] = picked
                            session.entries[idx] = session.entry(idx).copy(
                                targetKeyType = null,
                                targetKeyId = null,
                                targetResolved = false,
                                reviewBaseTags = emptyMap(),
                                replace = null,
                            )
                            session.focusedAnchors.remove(idx)
                            mapHost.onFocusMap(picked)
                            viewModel.resolveTargetState(
                                session, idx, tags, mapHost.gps(), picked,
                                mapHost.gpsTimeMs(), countryInfo.languageTag ?: "de",
                                force = true,
                            )
                        }
                    },
                    onRetryDownload = {
                        viewModel.resolveTargetState(
                            session, idx, tags, mapHost.gps(), searchCenter, mapHost.gpsTimeMs(),
                            countryInfo.languageTag ?: "de",
                            force = true,
                        )
                    },
                    placementRejectText = placementRejectText,
                )
                },
            )
            }
        }
        PhotoTagFlowStep.Review -> {
            val idx = session.poiIndex.coerceAtLeast(0)
            val entry = session.entry(idx)
            if (host is PhotoTagHost.MapSurvey && !entry.targetResolved) {
                LaunchedEffect(idx) { session.step = PhotoTagFlowStep.Target }
            }
            val (resolvedEl, _) = if (host is PhotoTagHost.MapSurvey) resolveTarget() else null to null
            LaunchedEffect(idx, host.ownerId, resolvedEl?.type, resolvedEl?.id) {
                if (entry.reviewBaseTags.isNotEmpty()) return@LaunchedEffect
                val snapshot = when (host) {
                    is PhotoTagHost.Editor -> host.element.tags
                    is PhotoTagHost.Places -> host.element?.tags
                    is PhotoTagHost.MapSurvey -> resolvedEl?.tags
                } ?: return@LaunchedEffect
                session.entries[idx] = entry.copy(reviewBaseTags = snapshot)
            }
            val originalTags = when (host) {
                is PhotoTagHost.Editor, is PhotoTagHost.Places, is PhotoTagHost.MapSurvey -> {
                    val rb = entry.reviewBaseTags
                    if (rb.isNotEmpty()) rb else when (host) {
                        is PhotoTagHost.Editor -> host.element.tags
                        is PhotoTagHost.Places -> host.element?.tags ?: emptyMap()
                        is PhotoTagHost.MapSurvey -> resolvedEl?.tags ?: emptyMap()
                    }
                }
            }
            val base = when (host) {
                is PhotoTagHost.Editor -> host.baseTags()
                is PhotoTagHost.Places -> host.baseTags()
                is PhotoTagHost.MapSurvey -> {
                    val rb = entry.reviewBaseTags
                    if (rb.isNotEmpty()) rb else resolvedEl?.tags ?: emptyMap()
                }
            }
            val proposals = engine.buildProposals(session.response!!, idx, base, countryCode = countryInfo.countryCode).rows
            val (targetEl, _) = when (host) {
                is PhotoTagHost.Places -> host.element to host.defaultPin
                is PhotoTagHost.Editor -> host.element to null
                is PhotoTagHost.MapSurvey -> resolveTarget()
            }
            val business = session.response!!.pois.getOrNull(idx)?.business.orEmpty()
            val review = reviewPhotoTags(
                original = originalTags,
                base = base,
                proposals = proposals,
                replace = entry.replace,
                choices = entry.choices,
                featureDictionary = featureDictionary,
                targetElement = targetEl,
                recognizedBusiness = business,
                isNewPlace = targetEl == null,
                countryCode = countryInfo.osmFeaturesCountryCode,
            )
            val taginfoLoadKey = "${session.analysis.analysisToken}:$idx:" +
                review.uncertainRows.joinToString { "${it.id}=${it.key}:${it.newValue}" }
            val uncertainTaginfoCounts = rememberPhotoTagUncertainTaginfoCounts(
                review.uncertainRows,
                taginfoLoadKey,
            )
            val reviewTargetLabel = targetEl?.tags?.get("name")
                ?: poiTags(idx)["name"]?.takeIf { it.isNotBlank() }
                ?: business.takeIf { it.isNotBlank() }
            val showSuccessorChoice = targetEl != null &&
                (entry.replace != null || review.replacePlace == null)
            val branchNoteReview: (@Composable () -> Unit)? = if ((session.response?.pois?.size ?: 0) > 1) {
                {
                    PhotoTagBranchTabs(
                        pois = session.response?.pois,
                        selectedIndex = idx,
                        saved = { session.entry(it).saved },
                        onSelect = { photoTagSelectBranch(session, it, mapSurvey = host is PhotoTagHost.MapSurvey) },
                    )
                }
            } else {
                null
            }
            BottomSheetFormScaffold(
                onDismissRequest = { confirmDiscard = true },
                header = flowTitle,
                note = branchNoteReview,
                content = {
                if (staleTagsMessage) {
                    Text(
                        stringResource(Res.string.poi_photo_ai_stale_tags),
                        color = MaterialTheme.colors.error,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                PhotoTagReviewSheet(
                    review = review,
                    targetLabel = reviewTargetLabel,
                    showEditorApply = host is PhotoTagHost.Editor,
                    showSuccessorChoice = showSuccessorChoice,
                    successorAnswer = entry.replace,
                    onReplaceAnswer = { rep ->
                        val e = session.entry(idx)
                        if (e.replace != rep) {
                            session.entries[idx] = e.withReplacement(rep)
                        }
                    },
                    onToggleRow = { id, ticked ->
                        val e = session.entry(idx)
                        session.entries[idx] = e.copy(choices = e.choices + (id to ticked))
                    },
                    onOpenTagsEditor = {
                        editTagsDraft = review.result
                        session.step = PhotoTagFlowStep.EditTags
                    },
                    onSave = { },
                    uncertainTaginfoCounts = uncertainTaginfoCounts,
                )
                },
                fab = {
                    FloatingOkButton(
                        visible = !entry.saved && review.canSave && (host !is PhotoTagHost.MapSurvey || entry.targetResolved),
                        onClick = {
                        fun saveExistingElementTags(el: Element, elementSnapshot: Map<String, String>) {
                            staleTagsMessage = false
                            val fresh = mapData.get(el.type, el.id)
                            if (fresh == null) {
                                if (host is PhotoTagHost.MapSurvey) session.step = PhotoTagFlowStep.Target
                                return
                            }
                            if (photoTagOsElementTagsStale(elementSnapshot, fresh.tags)) {
                                session.entries[idx] = entry.copy(reviewBaseTags = fresh.tags)
                                if (host is PhotoTagHost.Editor) {
                                    host.onRebaseForOsUpdate(elementSnapshot, fresh.tags)
                                }
                                staleTagsMessage = true
                                return
                            }
                            val userRemoved = originalTags.keys.filter { it !in base }.toSet()
                            val merged = mergePhotoTagReviewOnto(fresh.tags, base, review.result, userRemoved)
                            when (host) {
                                is PhotoTagHost.MapSurvey -> {
                                    val focus = mapData.getGeometry(fresh.type, fresh.id)?.center
                                    session.submitBranch(idx, focus, ::advanceAfterBranchSave) { done ->
                                        host.onSubmitExisting(fresh, merged, done)
                                    }
                                }
                                is PhotoTagHost.Editor -> {
                                    host.onApplyTags(emptyMap(), merged)
                                    closeFlow()
                                }
                                is PhotoTagHost.Places -> {
                                    host.onApplyTags(base, merged)
                                    closeFlow()
                                }
                            }
                        }
                        when (host) {
                            is PhotoTagHost.Editor -> {
                                host.applyReviewedTags(review.result) { saveExistingElementTags(host.element, originalTags) }
                                if (host.element.id == 0L) closeFlow()
                            }
                            is PhotoTagHost.Places -> host.element?.let { saveExistingElementTags(it, originalTags) }
                                ?: run {
                                    host.onApplyTags(base, review.result)
                                    closeFlow()
                                }
                            is PhotoTagHost.MapSurvey -> {
                                val el = resolveTarget().first
                                if (el != null) saveExistingElementTags(el, originalTags)
                                else {
                                    session.submitNewBranch(idx, review.result, ::advanceAfterBranchSave, host.onSubmitNew)
                                }
                            }
                        }
                        },
                    )
                },
            )
        }
        PhotoTagFlowStep.EditTags -> {
            val draft = editTagsDraft ?: emptyMap()
            val element = when (host) {
                is PhotoTagHost.Editor -> host.element
                is PhotoTagHost.Places -> host.element ?: Node(0, host.defaultPin ?: LatLon(0.0, 0.0), draft)
                is PhotoTagHost.MapSurvey -> resolveTarget().first
                    ?: Node(0, resolveTarget().second ?: host.mapCenter(), draft)
            }
            EditTagsForm(
                originalElement = element,
                initialTags = draft,
                enablePhotoTagAiButton = false,
                onConfirmed = { changes ->
                    val merged = element.tags.toMutableMap().also { changes.applyTo(it) }
                    val idx = session.poiIndex.coerceAtLeast(0)
                    val snapEntry = session.entry(idx)
                    val elementSnapshot = snapEntry.reviewBaseTags.ifEmpty { element.tags }
                    fun goBackToReviewStale(freshTags: Map<String, String>) {
                        staleTagsMessage = true
                        session.entries[idx] = snapEntry.copy(reviewBaseTags = freshTags)
                        if (host is PhotoTagHost.Editor) {
                            host.onRebaseForOsUpdate(elementSnapshot, freshTags)
                        } else {
                            editTagsDraft?.let { draft ->
                                editTagsDraft = rebasePhotoTagDraftAfterOsUpdate(elementSnapshot, freshTags, draft)
                            }
                        }
                        editTagsDraft = null
                        session.step = PhotoTagFlowStep.Review
                    }
                    when (host) {
                        is PhotoTagHost.Editor -> {
                            val fresh = mapData.get(host.element.type, host.element.id) ?: host.element
                            if (photoTagOsElementTagsStale(elementSnapshot, fresh.tags)) {
                                goBackToReviewStale(fresh.tags)
                            } else {
                                host.onApplyTags(emptyMap(), merged)
                                closeFlow()
                            }
                        }
                        is PhotoTagHost.Places -> {
                            val el = host.element
                            if (el == null) {
                                host.onApplyTags(emptyMap(), merged)
                                closeFlow()
                            } else {
                                val fresh = mapData.get(el.type, el.id) ?: el
                                if (photoTagOsElementTagsStale(elementSnapshot, fresh.tags)) {
                                    goBackToReviewStale(fresh.tags)
                                } else {
                                    host.onApplyTags(emptyMap(), merged)
                                    closeFlow()
                                }
                            }
                        }
                        is PhotoTagHost.MapSurvey -> {
                            val el = resolveTarget().first
                            if (el != null) {
                                val fresh = mapData.get(el.type, el.id)
                                if (fresh != null && photoTagOsElementTagsStale(elementSnapshot, fresh.tags)) {
                                    goBackToReviewStale(fresh.tags)
                                } else {
                                    val focus = mapData.getGeometry((fresh ?: el).type, (fresh ?: el).id)?.center
                                    session.submitBranch(idx, focus, ::advanceAfterBranchSave) { done ->
                                        host.onSubmitExisting(fresh ?: el, merged, done)
                                    }
                                }
                            } else {
                                session.submitNewBranch(idx, merged, ::advanceAfterBranchSave, host.onSubmitNew)
                            }
                        }
                    }
                },
                onDismiss = {
                    editTagsDraft = null
                    session.step = PhotoTagFlowStep.Review
                },
            )
        }
    }

    if (confirmDiscard) {
        ConfirmDiscardDialog(
            onDismissRequest = { confirmDiscard = false },
            onConfirmed = {
                confirmDiscard = false
                closeFlow()
            },
        )
    }
    confirmAbortAnalysis?.let { onAbort ->
        ConfirmationDialog(
            onDismissRequest = { session.cancelCapture(); confirmAbortAnalysis = null },
            onConfirmed = {
                session.analysis.cancel()
                confirmAbortAnalysis = null
                onAbort()
            },
            title = { Text(stringResource(Res.string.poi_photo_ai_abort_analysis_title)) },
            text = { Text(stringResource(Res.string.poi_photo_ai_abort_analysis_message)) },
            confirmButtonText = stringResource(Res.string.confirmation_discard_positive),
            cancelButtonText = stringResource(Res.string.short_no_answer_on_button),
        )
    }
}