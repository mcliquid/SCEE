package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.util.math.distanceTo

/** Suggested pin for a new place: always the resolved address anchor, never search/GPS fallback. */
fun photoTagNewPoiPinPosition(addressAnchor: LatLon): LatLon = addressAnchor

fun photoTagPlacementAnchor(result: PhotoTagTargetResolveResult?): LatLon? =
    result?.anchor?.position ?: result?.newPoiPin

/** Skip placement confirm when anchor is exact, nothing auto-matched, and address is not occupied. */
fun photoTagSkipNewPoiPlacement(result: PhotoTagTargetResolveResult?): Boolean {
    result ?: return false
    if (result.loadState != PhotoTagTargetLoadState.Ready) return false
    if (result.autoTarget != null) return false
    if (result.anchor?.exact != true) return false
    if (result.candidates.any { it.tier == PhotoTagCandidateTier.SameAddress }) return false
    return true
}

fun photoTagMayStartNewPoiPlacement(
    loadState: PhotoTagTargetLoadState,
    anchor: PhotoTagAnchor?,
): Boolean = loadState == PhotoTagTargetLoadState.Ready && anchor != null

/** Block save when the confirmed pin is outside the active address radius. */
fun photoTagNewPinSaveAllowed(pin: LatLon, resolvedAnchor: LatLon?): Boolean =
    resolvedAnchor != null && pin.distanceTo(resolvedAnchor) <= PHOTO_TAG_CANDIDATE_RADIUS_METERS

internal fun photoTagCandidateConsistentWithAnchor(
    candidate: PhotoTagPlaceCandidate,
    anchor: LatLon,
    hints: PhotoTagMatchHints,
): Boolean {
    if (candidate.distanceToAnchorMeters > PHOTO_TAG_EXACT_ANCHOR_NEAR_METERS) return false
    val hintCity = hints.addrCity?.trim()?.lowercase()
    val tagCity = candidate.tags["addr:city"]?.trim()?.lowercase()
    if (hintCity != null && tagCity != null && hintCity != tagCity) return false
    return candidate.position.distanceTo(anchor) <= PHOTO_TAG_CANDIDATE_RADIUS_METERS
}