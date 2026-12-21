package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.ElementKey
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.poi_photo_ai.OpenRouterPhotoTagClient
import de.westnordost.streetcomplete.data.poi_photo_ai.OpenRouterPhotoTagModels
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagAnalyzeError
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagAnalyzeException
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPlaceCandidate
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagResponse
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetResolveResult
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetResolver
import de.westnordost.streetcomplete.data.poi_photo_ai.pickAutomaticPhotoTagTarget
import de.westnordost.streetcomplete.data.poi_photo_ai.runPhotoTagAnalyzeIfModelKnown
import de.westnordost.streetcomplete.data.preferences.OpenRouterApiKeyStore
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_error_invalid
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_error_server
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_error_payment
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_error_rate_limit
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_error_timeout
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_error_unauthorized
import de.westnordost.streetcomplete.resources.poi_photo_ai_image_error
import de.westnordost.streetcomplete.resources.poi_photo_ai_model_invalid
import de.westnordost.streetcomplete.resources.poi_photo_ai_network_error
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_error_empty
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_error_unreadable

sealed interface PhotoTagOpenResult {
    data class Ready(val session: PhotoTagSession) : PhotoTagOpenResult
    data object NeedsAbortConfirm : PhotoTagOpenResult
}

class PhotoTagSessionViewModel(
    private val prefs: Preferences,
    private val apiKeyStore: OpenRouterApiKeyStore,
    private val client: OpenRouterPhotoTagClient,
    private val mapData: MapDataWithEditsSource,
    private val targetResolver: PhotoTagTargetResolver,
) : ViewModel() {
    var session: PhotoTagSession? = null
        private set
    private var owner: String? = null
    private val targetJobs = mutableMapOf<Int, Job>()
    private val targetResolveGeneration = mutableMapOf<Int, Int>()

    fun tryOpen(ownerId: String): PhotoTagOpenResult {
        if (session != null && owner != ownerId && session!!.analysis.busy) {
            return PhotoTagOpenResult.NeedsAbortConfirm
        }
        return PhotoTagOpenResult.Ready(open(ownerId))
    }

    fun open(ownerId: String): PhotoTagSession {
        if (session != null && owner == ownerId) return session!!
        end()
        owner = ownerId
        return PhotoTagSession().also { session = it }
    }

    override fun onCleared() = end()

    fun end() {
        session?.close()
        targetJobs.values.forEach { it.cancel() }
        targetJobs.clear()
        session = null
        owner = null
    }

    fun selectedModelId(): String? =
        OpenRouterPhotoTagModels.resolveStoredModelId(prefs.getStringOrNull(Prefs.POI_PHOTO_AI_MODEL))?.modelId

    fun runAnalyze(session: PhotoTagSession, countryInfo: CountryInfo, onStepAdvanced: () -> Unit) {
        val model = selectedModelId() ?: return
        session.errorRes = null
        session.startAnalysis(viewModelScope, analyze = { bytes ->
            withContext(Dispatchers.IO) {
                val id = prefs.getStringOrNull(Prefs.POI_PHOTO_AI_MODEL)
                if (OpenRouterPhotoTagModels.resolveStoredModelId(id)?.modelId != model) return@withContext null
                val key = apiKeyStore.get()
                    ?: throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.Unauthorized)
                runPhotoTagAnalyzeIfModelKnown(id, key, bytes, countryInfo.countryCode ?: "DE", client)?.response
            }
        }, onStepAdvanced = onStepAdvanced, onError = {
            session.errorRes = when (it) {
                null -> Res.string.poi_photo_ai_model_invalid
                is PhotoTagAnalyzeException -> photoTagAnalyzeUserMessage(it)
                else -> if (session.analysis.jpeg == null) Res.string.poi_photo_ai_image_error
                    else Res.string.poi_photo_ai_analyze_error_unauthorized
            }
        })
    }

    fun resolveTargetState(
        session: PhotoTagSession,
        poiIndex: Int,
        tagMap: Map<String, String>,
        gps: LatLon?,
        mapCenter: LatLon,
        gpsTimeMs: Long? = null,
        photonLanguage: String,
        force: Boolean = false,
    ) {
        if (!force && session.targetResults.containsKey(poiIndex) && session.targetResolving[poiIndex] != true) {
            return
        }
        if (force) session.searchBiasCenter.remove(poiIndex)
        val version = session.analysisVersion
        val generation = (targetResolveGeneration[poiIndex] ?: 0) + 1
        targetResolveGeneration[poiIndex] = generation
        targetJobs[poiIndex]?.cancel()
        session.targetResolving[poiIndex] = true
        session.targetResults.remove(poiIndex)
        val job = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    targetResolver.resolveTargetForEntry(
                        tagMap = tagMap,
                        gps = gps,
                        mapCenter = mapCenter,
                        gpsTimeMs = gpsTimeMs,
                        photonLanguage = photonLanguage,
                    )
                }
                if (session.analysisVersion == version && targetResolveGeneration[poiIndex] == generation) {
                    session.targetResults[poiIndex] = result
                    session.targetCandidates[poiIndex] = result.candidates
                    result.anchor?.position?.let { session.targetSearchAnchor[poiIndex] = it }
                }
            } finally {
                if (session.analysisVersion == version && targetResolveGeneration[poiIndex] == generation) {
                    session.targetResolving[poiIndex] = false
                }
            }
        }
        targetJobs[poiIndex] = job
    }

    fun element(key: ElementKey): Element? = mapData.get(key.type, key.id)

    fun pickAutoTarget(candidates: List<PhotoTagPlaceCandidate>): PhotoTagPlaceCandidate? =
        pickAutomaticPhotoTagTarget(candidates)

}

internal fun photoTagAnalyzeUserMessage(e: PhotoTagAnalyzeException): StringResource = when (e.error) {
    PhotoTagAnalyzeError.Unauthorized -> Res.string.poi_photo_ai_analyze_error_unauthorized
    PhotoTagAnalyzeError.PaymentRequired -> Res.string.poi_photo_ai_analyze_error_payment
    PhotoTagAnalyzeError.RateLimited -> Res.string.poi_photo_ai_analyze_error_rate_limit
    PhotoTagAnalyzeError.Timeout -> Res.string.poi_photo_ai_analyze_error_timeout
    PhotoTagAnalyzeError.ApiError -> Res.string.poi_photo_ai_analyze_error_server
    PhotoTagAnalyzeError.InvalidResponse -> Res.string.poi_photo_ai_analyze_error_invalid
    PhotoTagAnalyzeError.Network -> Res.string.poi_photo_ai_network_error
}

internal fun applyPhotoTagAnalyzeSuccess(
    session: PhotoTagSession,
    response: PhotoTagResponse,
    input: PhotoTagFingerprint,
    onStepAdvanced: () -> Unit,
) {
    if (response.pois.isEmpty()) {
        session.analysis.restoreResponse(session.response)
        session.errorRes = if (response.unreadable.isNotEmpty()) {
            Res.string.poi_photo_ai_analyze_error_unreadable
        } else {
            Res.string.poi_photo_ai_analyze_error_empty
        }
    } else {
        session.bindResponse(response, input)
        if (session.step == PhotoTagFlowStep.Photo) onStepAdvanced()
    }
}