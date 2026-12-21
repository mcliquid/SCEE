package de.westnordost.streetcomplete.ui.poi_photo_ai

import de.westnordost.streetcomplete.data.osm.mapdata.ElementKey
import de.westnordost.streetcomplete.data.osm.mapdata.ElementType
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetResolveResult
import de.westnordost.streetcomplete.data.poi_photo_ai.PHOTO_TAG_GPS_MAX_AGE_MS
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagMatchHintsFromTags
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagPlacementAnchor
import de.westnordost.streetcomplete.util.ktx.nowAsEpochMilliseconds
internal fun photoTagCompactAddress(tagMap: Map<String, String>): String? {
    val streetLine = tagMap["addr:street"]?.let { street ->
        tagMap["addr:housenumber"]?.let { "$street $it" } ?: street
    }
    val cityLine = listOfNotNull(tagMap["addr:postcode"], tagMap["addr:city"])
        .joinToString(" ")
        .takeIf { it.isNotBlank() }
    return listOfNotNull(streetLine, cityLine).joinToString(", ").ifBlank { null }
}

internal fun photoTagResolveSearchCenter(
    session: PhotoTagSession,
    branchIndex: Int,
    gps: LatLon?,
    liveMapCenter: LatLon,
    tagMap: Map<String, String> = emptyMap(),
    gpsTimeMs: Long? = null,
    nowMs: Long = nowAsEpochMilliseconds(),
): LatLon {
    session.searchBiasCenter[branchIndex]?.let { return it }
    session.targetSearchAnchor[branchIndex]?.let { return it }
    val hints = photoTagMatchHintsFromTags(tagMap)
    val freshGps = gps?.takeIf { gpsTimeMs == null || nowMs - gpsTimeMs <= PHOTO_TAG_GPS_MAX_AGE_MS }
    return if (hints.addrCity != null || hints.addrPostcode != null || hints.addrStreet != null) {
        liveMapCenter
    } else {
        freshGps ?: liveMapCenter
    }
}

internal fun photoTagBranchMapFocus(
    targetResult: PhotoTagTargetResolveResult?,
    entry: PhotoTagEntryPersist,
): LatLon? {
    if (entry.newPinLat != null && entry.newPinLon != null) {
        return LatLon(entry.newPinLat!!, entry.newPinLon!!)
    }
    return targetResult?.anchor?.position ?: targetResult?.newPoiPin
}

internal fun photoTagRequestBranchMapFocus(session: PhotoTagSession, branchIndex: Int) {
    session.focusedAnchors.remove(branchIndex)
    session.branchMapFocusEpoch[branchIndex] = (session.branchMapFocusEpoch[branchIndex] ?: 0) + 1
}

internal fun photoTagActivateBranchForTarget(session: PhotoTagSession, branchIndex: Int) {
    session.poiIndex = branchIndex
    photoTagRequestBranchMapFocus(session, branchIndex)
    session.step = PhotoTagFlowStep.Target
}

internal fun photoTagResolveBranchMapFocus(
    session: PhotoTagSession,
    branchIndex: Int,
    existingElementCenter: (ElementKey) -> LatLon?,
): LatLon? {
    val entry = session.entry(branchIndex)
    if (entry.targetKeyType != null && entry.targetKeyId != null) {
        val key = ElementKey(ElementType.valueOf(entry.targetKeyType!!), entry.targetKeyId!!)
        existingElementCenter(key)?.let { return it }
    }
    return photoTagBranchMapFocus(session.targetResults[branchIndex], entry)
}

internal fun photoTagSelectBranch(
    session: PhotoTagSession,
    newIndex: Int,
    mapSurvey: Boolean,
) {
    if (newIndex == session.poiIndex || session.entry(newIndex).saved) return
    session.poiIndex = newIndex
    photoTagRequestBranchMapFocus(session, newIndex)
    session.pendingNewPlacement.remove(newIndex)
    if (mapSurvey && session.step == PhotoTagFlowStep.Review && !session.entry(newIndex).targetResolved) {
        session.step = PhotoTagFlowStep.Target
    }
}

internal fun photoTagShouldConsumeMapClick(clickMs: Long, consumedMs: Long): Boolean =
    clickMs > consumedMs

internal fun PhotoTagSession.placementAnchor(index: Int): LatLon? =
    photoTagPlacementAnchor(targetResults[index]) ?: targetSearchAnchor[index]

internal fun PhotoTagSession.startPlacement(index: Int, pin: LatLon, lastClick: Long?) {
    consumedMapClickMs = maxOf(consumedMapClickMs, lastClick ?: 0L)
    pendingNewPlacement[index] = pin
    focusedAnchors.remove(index)
}

internal fun PhotoTagSession.movePlacement(index: Int, timestamp: Long, position: LatLon) {
    if (poiIndex != index || index !in pendingNewPlacement ||
        !photoTagShouldConsumeMapClick(timestamp, consumedMapClickMs)) return
    consumedMapClickMs = timestamp
    pendingNewPlacement[index] = position
}

internal fun photoTagNewPinForEntry(entry: PhotoTagEntryPersist): LatLon? {
    if (!entry.targetResolved || entry.targetKeyType != null) return null
    val lat = entry.newPinLat ?: return null
    val lon = entry.newPinLon ?: return null
    return LatLon(lat, lon)
}