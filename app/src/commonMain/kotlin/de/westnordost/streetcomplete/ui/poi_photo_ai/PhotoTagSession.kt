package de.westnordost.streetcomplete.ui.poi_photo_ai

import java.io.File
import de.westnordost.streetcomplete.ui.util.photo.PhotoCameraSession
import de.westnordost.streetcomplete.ui.util.photo.preparePhotoForAi
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.path
import kotlinx.coroutines.CoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.westnordost.streetcomplete.data.osm.edits.create.CreateNodeAction
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.poi_photo_ai_placement_rejected
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagNewPinSaveAllowed
import de.westnordost.streetcomplete.data.osm.mapdata.ElementKey
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPlaceCandidate
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagResponse
import de.westnordost.streetcomplete.ui.util.photo.PhotoCropRect
import de.westnordost.streetcomplete.ui.util.photo.rotated

enum class PhotoTagFlowStep { Photo, PickBusiness, Target, Review, EditTags }

sealed interface PhotoTagTargetChoice {
    data class Existing(val key: ElementKey, val pin: LatLon?) : PhotoTagTargetChoice
    data class New(val pin: LatLon) : PhotoTagTargetChoice
}

data class PhotoTagEntryPersist(
    val replace: Boolean? = null,
    val choices: Map<String, Boolean> = emptyMap(),
    val targetKeyType: String? = null,
    val targetKeyId: Long? = null,
    val newPinLat: Double? = null,
    val newPinLon: Double? = null,
    val saved: Boolean = false,
    /** OSM tags of the target the review is based on. Null if not known (yet), an existing element may have none. */
    val reviewBaseTags: Map<String, String>? = null,
    /** User confirmed target on map survey (existing element or chosen new pin). */
    val targetResolved: Boolean = false,
) {
    fun withReplacement(answer: Boolean) = copy(replace = answer)
}

data class PhotoTagFingerprint(
    val path: String?,
    val rotation: Int,
    val crop: PhotoCropRect,
)

/** One photo flow: analysis result and per-POI user choices. */
class PhotoTagSession {
    val analysis = PhotoAnalysisSession()
    private var capture: PhotoCameraSession? = null
    private var pendingCapture: PhotoCameraSession? = null

    val hasPendingCapture get() = pendingCapture != null

    fun startCapture(cache: File): PlatformFile {
        cancelCapture()
        val camera = PhotoCameraSession(cache)
        pendingCapture = camera
        return PlatformFile(camera.start())
    }

    fun cancelCapture() {
        pendingCapture?.close()
        pendingCapture = null
    }

    fun selectPhoto(file: PlatformFile, fromCamera: Boolean) {
        resetPhoto()
        capture?.close()
        if (!fromCamera) cancelCapture()
        capture = pendingCapture
        pendingCapture = null
        analysis.select(file)
    }

    fun close() {
        analysis.cancel()
        cancelCapture()
        capture?.close()
        capture = null
    }

    var rotation by mutableIntStateOf(0)
        private set
    var crop by mutableStateOf(PhotoCropRect())
        private set

    fun changeCrop(value: PhotoCropRect) {
        if (!analysis.busy) crop = value
    }

    fun changeRotation(turns: Int) {
        if (analysis.busy) return
        val delta = (turns - rotation + 4) % 4
        if (delta == 1 || delta == 3) crop = crop.rotated(delta == 1)
        rotation = turns
    }

    var errorRes by mutableStateOf<org.jetbrains.compose.resources.StringResource?>(null)

    var response by mutableStateOf<PhotoTagResponse?>(null)
    var analyzedFingerprint by mutableStateOf<PhotoTagFingerprint?>(null)

    var poiIndex by mutableIntStateOf(0)
    var step by mutableStateOf(PhotoTagFlowStep.Photo)

    val entries = mutableStateMapOf<Int, PhotoTagEntryPersist>()
    val targetCandidates = mutableStateMapOf<Int, List<PhotoTagPlaceCandidate>>()
    val targetResults = mutableStateMapOf<Int, de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetResolveResult>()
    val targetResolving = mutableStateMapOf<Int, Boolean>()
    /** Search or map focus bias for target resolution per POI tab. */
    val searchBiasCenter = mutableStateMapOf<Int, LatLon>()
    /** Stable search center per branch until address bias or retry overrides it. */
    val targetSearchAnchor = mutableStateMapOf<Int, LatLon>()
    /** Map focus already applied for this anchor per branch (avoids refocus on pan). */
    val focusedAnchors = mutableStateMapOf<Int, LatLon>()
    /** Last consumed map tap (epoch ms); older clicks are ignored on Target re-entry. */
    var consumedMapClickMs by mutableLongStateOf(0L)
    /** Bumped when the active branch changes; triggers one map focus for that branch. */
    val branchMapFocusEpoch = mutableStateMapOf<Int, Int>()
    /** Pin position while user confirms new-POI placement (per branch). */
    val pendingNewPlacement = mutableStateMapOf<Int, LatLon>()
    var placementRejectRes by mutableStateOf<org.jetbrains.compose.resources.StringResource?>(null)

    var analysisVersion = 0
        private set

    internal fun startAnalysis(
        scope: CoroutineScope,
        analyze: suspend (ByteArray) -> PhotoTagResponse?,
        onStepAdvanced: () -> Unit,
        onError: (Exception?) -> Unit,
        encode: suspend (PlatformFile, Int, PhotoCropRect?) -> ByteArray = ::preparePhotoForAi,
    ) {
        val input = fingerprint(analysis.selectedFile?.path)
        analysis.start(scope, input, analyze, { result ->
            if (input == fingerprint(analysis.selectedFile?.path)) {
                applyPhotoTagAnalyzeSuccess(this, result, input, onStepAdvanced)
            }
        }, onError, encode)
    }

    fun bindResponse(result: PhotoTagResponse, input: PhotoTagFingerprint) {
        clearBranches()
        response = result
        analyzedFingerprint = input
        analysis.restoreResponse(result)
    }

    fun fingerprint(filePath: String?) = PhotoTagFingerprint(filePath, rotation, crop)

    fun responseMatchesCurrent(filePath: String?): Boolean {
        return response != null && analyzedFingerprint == fingerprint(filePath)
    }

    fun entry(index: Int) = entries.getOrPut(index) { PhotoTagEntryPersist() }

    fun resetPhoto() {
        rotation = 0
        crop = PhotoCropRect()
        errorRes = null
        response = null
        analyzedFingerprint = null
        clearBranches()
        step = PhotoTagFlowStep.Photo
        analysis.invalidate()
    }

    private fun clearBranches() {
        analysisVersion++
        poiIndex = 0
        entries.clear()
        targetCandidates.clear()
        targetResults.clear()
        targetResolving.clear()
        searchBiasCenter.clear()
        targetSearchAnchor.clear()
        focusedAnchors.clear()
        consumedMapClickMs = 0L
        pendingNewPlacement.clear()
        placementRejectRes = null
        branchMapFocusEpoch.clear()
    }

    internal fun submitNewBranch(
        index: Int,
        tags: Map<String, String>,
        advance: (LatLon?) -> Unit,
        submit: (CreateNodeAction, () -> Unit) -> Unit,
    ) {
        val pin = photoTagNewPinForEntry(entry(index)) ?: return
        if (!photoTagNewPinSaveAllowed(pin, placementAnchor(index))) {
            placementRejectRes = Res.string.poi_photo_ai_placement_rejected
            return
        }
        placementRejectRes = null
        submitBranch(index, pin, advance) { done -> submit(CreateNodeAction(pin, tags), done) }
    }

    internal fun submitBranch(
        index: Int,
        focus: LatLon?,
        advance: (LatLon?) -> Unit,
        submit: (onSaved: () -> Unit) -> Unit,
    ) {
        if (entry(index).saved) return
        val version = analysisVersion
        submit {
            if (version == analysisVersion && !entry(index).saved) {
                entries[index] = entry(index).copy(saved = true)
                advance(focus)
            }
        }
    }
}
