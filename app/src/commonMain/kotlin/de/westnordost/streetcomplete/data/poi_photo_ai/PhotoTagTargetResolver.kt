package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.ApplicationConstants
import de.westnordost.streetcomplete.data.download.DownloadController
import de.westnordost.streetcomplete.data.download.DownloadProgressSource
import de.westnordost.streetcomplete.data.download.tiles.DownloadedTilesSource
import de.westnordost.streetcomplete.data.download.tiles.enclosingTilesRect
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.mapdata.BoundingBox
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.search.PhotonQuery
import de.westnordost.streetcomplete.data.search.PhotonSearchClient
import de.westnordost.streetcomplete.data.search.SearchException
import de.westnordost.streetcomplete.util.ktx.nowAsEpochMilliseconds
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

const val PHOTO_TAG_GPS_MAX_AGE_MS = 120_000L

enum class PhotoTagTargetLoadState { Ready, LoadingTiles, Error, NeedsPhoton }

data class PhotoTagTargetResolveResult(
    val candidates: List<PhotoTagPlaceCandidate>,
    val loadState: PhotoTagTargetLoadState,
    val anchor: PhotoTagAnchor?,
    val autoTarget: PhotoTagPlaceCandidate?,
    val newPoiPin: LatLon,
)

class PhotoTagTargetResolver(
    private val mapData: MapDataWithEditsSource,
    private val photon: PhotonSearchClient,
    private val downloadController: DownloadController,
    private val downloadedTiles: DownloadedTilesSource,
    private val downloadProgress: DownloadProgressSource,
) {
    suspend fun resolveTargetForEntry(
        tagMap: Map<String, String>,
        gps: LatLon?,
        mapCenter: LatLon,
        gpsTimeMs: Long? = null,
        photonLanguage: String = "de",
        nowMs: Long = nowAsEpochMilliseconds(),
    ): PhotoTagTargetResolveResult {
        val hints = photoTagMatchHintsFromTags(tagMap)
        val searchCenter = mapCenter
        val freshGps = gps?.takeIf { gpsTimeMs == null || nowMs - gpsTimeMs <= PHOTO_TAG_GPS_MAX_AGE_MS }
        val gpsOnly = hints.addrStreet == null && hints.addrPostcode == null && hints.addrCity == null

        val localBbox = photoTagLocalSearchBbox(searchCenter)
        val localElements = loadElementsWithCenters(localBbox)
        val localAddressPin = findPhotoTagAddressPins(localElements, hints, searchCenter)

        if (!gpsOnly && localAddressPin != null) {
            val anchor = PhotoTagAnchor(localAddressPin.position, exact = true)
            if (tilesCover(anchor.position)) {
                val localCandidates = matchPhotoTagPlaceCandidates(localElements, anchor.position, hints)
                pickAutomaticPhotoTagTarget(localCandidates, anchor.position, hints)?.let { auto ->
                    return result(localCandidates, PhotoTagTargetLoadState.Ready, anchor, auto, localAddressPin.position)
                }
            }
        }

        var photonAnchor: PhotoTagAnchor? = null
        when (val query = photoTagPhotonQuery(hints)) {
            null -> {
                if (hints.addrStreet != null && hints.addrCity.isNullOrBlank() && hints.addrPostcode.isNullOrBlank()) {
                    val anchor = photoTagResolveAnchor(
                        hints, localAddressPin, freshGps, mapCenter,
                    )
                    val pin = localAddressPin?.position ?: anchor.position
                    if (tilesCover(anchor.position)) {
                        val candidateElements = loadElementsWithCenters(photoTagDownloadBbox(anchor.position))
                        val candidates = matchPhotoTagPlaceCandidates(
                            candidateElements,
                            anchor.position,
                            hints,
                            gpsOnlyAnchor = gpsOnly && freshGps != null,
                        )
                        if (candidates.isNotEmpty()) {
                            val auto = pickAutomaticPhotoTagTarget(candidates, anchor.position, hints)
                            return result(candidates, PhotoTagTargetLoadState.Ready, anchor, auto, pin)
                        }
                    }
                    return result(emptyList(), PhotoTagTargetLoadState.NeedsPhoton, anchor, null, pin)
                }
            }
            else -> {
                try {
                    val places = photon.search(PhotonQuery(query, searchCenter, 10.0, photonLanguage))
                    val anchors = places.mapNotNull { photoTagAnchorFromPhoton(it, hints) }
                    photonAnchor = anchors.firstOrNull { it.exact } ?: anchors.firstOrNull()
                } catch (_: SearchException) {
                    return result(emptyList(), PhotoTagTargetLoadState.Error, null, null, searchCenter)
                }
            }
        }

        val anchor = photonAnchor ?: photoTagResolveAnchor(
            hints,
            localAddressPin,
            freshGps,
            mapCenter,
        )
        val pin = anchor.position

        if (!tilesCover(anchor.position)) {
            val bbox = photoTagDownloadBbox(anchor.position)
            try {
                awaitTiles(bbox)
            } catch (_: Exception) {
                return result(emptyList(), PhotoTagTargetLoadState.Error, anchor, null, pin)
            }
        }

        val candidateElements = loadElementsWithCenters(photoTagDownloadBbox(anchor.position))
        val candidates = matchPhotoTagPlaceCandidates(
            candidateElements,
            anchor.position,
            hints,
            gpsOnlyAnchor = gpsOnly && freshGps != null,
        )
        val auto = pickAutomaticPhotoTagTarget(candidates, anchor.position, hints)
        return result(candidates, PhotoTagTargetLoadState.Ready, anchor, auto, pin)
    }

    private fun result(
        candidates: List<PhotoTagPlaceCandidate>,
        loadState: PhotoTagTargetLoadState,
        anchor: PhotoTagAnchor?,
        autoTarget: PhotoTagPlaceCandidate?,
        pin: LatLon,
    ): PhotoTagTargetResolveResult {
        val sorted = candidates.sortedWith(compareBy({ it.tier }, { it.distanceToAnchorMeters })).take(6)
        return PhotoTagTargetResolveResult(
            candidates = sorted,
            loadState = loadState,
            anchor = anchor,
            autoTarget = autoTarget,
            newPoiPin = photoTagNewPoiPinPosition(pin),
        )
    }

    private fun loadElementsWithCenters(bbox: BoundingBox): List<Pair<Element, LatLon>> {
        val data = mapData.getMapDataWithGeometry(bbox)
        return data.mapNotNull { el ->
            val center = data.getGeometry(el.type, el.id)?.center ?: return@mapNotNull null
            el to center
        }
    }

    private fun tilesCover(anchor: LatLon): Boolean {
        val rect = photoTagDownloadBbox(anchor).enclosingTilesRect(ApplicationConstants.DOWNLOAD_TILE_ZOOM)
        return downloadedTiles.contains(rect, 0L)
    }

    private suspend fun awaitTiles(bbox: BoundingBox) {
        val rect = bbox.enclosingTilesRect(ApplicationConstants.DOWNLOAD_TILE_ZOOM)
        if (downloadedTiles.contains(rect, 0L)) return
        downloadController.download(bbox, isUserInitiated = true, enqueue = true)
        suspendCancellableCoroutine { cont ->
            lateinit var tilesListener: DownloadedTilesSource.Listener
            val progressListener = object : DownloadProgressSource.Listener {
                override fun onError(e: Exception) {
                    downloadedTiles.removeListener(tilesListener)
                    downloadProgress.removeListener(this)
                    cont.resumeWithException(e)
                }
            }
            tilesListener = object : DownloadedTilesSource.Listener {
                override fun onUpdated() {
                    if (downloadedTiles.contains(rect, 0L)) {
                        downloadedTiles.removeListener(this)
                        downloadProgress.removeListener(progressListener)
                        cont.resume(Unit) { }
                    }
                }
            }
            downloadedTiles.addListener(tilesListener)
            downloadProgress.addListener(progressListener)
            if (downloadedTiles.contains(rect, 0L)) {
                downloadedTiles.removeListener(tilesListener)
                downloadProgress.removeListener(progressListener)
                cont.resume(Unit) { }
            }
            cont.invokeOnCancellation {
                downloadedTiles.removeListener(tilesListener)
                downloadProgress.removeListener(progressListener)
            }
        }
    }
}