package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.data.osm.geometry.ElementPointGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.ElementKey
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.osm.places.isPlaceOrDisusedPlace
import de.westnordost.streetcomplete.data.search.PhotonPlace
import de.westnordost.streetcomplete.data.search.PlaceType
import de.westnordost.streetcomplete.util.math.distanceTo
import de.westnordost.streetcomplete.util.math.enclosingBoundingBox

data class PhotoTagAnchor(val position: LatLon, val exact: Boolean)

enum class PhotoTagPinKind { Entrance, AddressNode, BuildingCenter, Anchor, Gps, MapCenter }

data class PhotoTagAddressPin(val position: LatLon, val kind: PhotoTagPinKind)

/** Photon query text or null when lookup must not run (street only without city/postcode). */
fun photoTagPhotonQuery(hints: PhotoTagMatchHints): String? {
    val cityPart = listOfNotNull(hints.addrPostcode, hints.addrCity).joinToString(" ").trim()
    if (hints.addrStreet != null) {
        if (cityPart.isBlank()) return null
        return listOfNotNull(hints.addrStreet, hints.addrHousenumber, cityPart).joinToString(", ")
    }
    if (hints.name != null && hints.addrCity != null) {
        return "${hints.name}, ${hints.addrCity}"
    }
    return null
}

fun photoTagAcceptPhotonPlace(place: PhotonPlace, hints: PhotoTagMatchHints): Boolean {
    val cityPart = listOfNotNull(hints.addrPostcode, hints.addrCity)
        .firstOrNull { it.isNotBlank() } ?: return false
    val hay = "${place.name} ${place.context}".lowercase()
    return hay.contains(cityPart.lowercase())
}

fun photoTagAnchorFromPhoton(place: PhotonPlace, hints: PhotoTagMatchHints): PhotoTagAnchor? {
    if (!photoTagAcceptPhotonPlace(place, hints)) return null
    val exact = place.type == PlaceType.Address &&
        photoTagStreetEqual(place.street, hints.addrStreet) &&
        !place.houseNumber.isNullOrBlank() &&
        place.houseNumber.replace(" ", "").equals(hints.addrHousenumber?.replace(" ", ""), ignoreCase = true) &&
        (hints.addrCity == null || hints.addrCity.equals(place.city, ignoreCase = true)) &&
        (hints.addrPostcode == null || hints.addrPostcode == place.postcode)
    return PhotoTagAnchor(place.position, exact = exact)
}

/** Address nodes / entrances / buildings for pin placement, not as targets. */
fun findPhotoTagAddressPins(
    elements: Iterable<Pair<Element, LatLon>>,
    hints: PhotoTagMatchHints,
    near: LatLon,
    radiusMeters: Double = PHOTO_TAG_CANDIDATE_RADIUS_METERS,
): PhotoTagAddressPin? {
    val matching = elements.mapNotNull { (el, pos) ->
        if (pos.distanceTo(near) > radiusMeters) return@mapNotNull null
        if (!photoTagAddressMatches(el.tags, hints)) return@mapNotNull null
        val kind = when {
            el.tags["entrance"] != null -> PhotoTagPinKind.Entrance
            el.tags.containsKey("addr:street") -> PhotoTagPinKind.AddressNode
            el.tags["building"] != null -> PhotoTagPinKind.BuildingCenter
            else -> return@mapNotNull null
        }
        kind to pos
    }
    return matching.minByOrNull { pinPriority(it.first) }?.let { PhotoTagAddressPin(it.second, it.first) }
}

private fun pinPriority(kind: PhotoTagPinKind) = when (kind) {
    PhotoTagPinKind.Entrance -> 0
    PhotoTagPinKind.AddressNode -> 1
    PhotoTagPinKind.BuildingCenter -> 2
    else -> 3
}

fun photoTagResolveAnchor(
    hints: PhotoTagMatchHints,
    addressPin: PhotoTagAddressPin?,
    gps: LatLon?,
    mapCenter: LatLon,
): PhotoTagAnchor {
    addressPin?.let { return PhotoTagAnchor(it.position, exact = true) }
    val hasAddress = hints.addrStreet != null || hints.addrPostcode != null || hints.addrCity != null
    if (!hasAddress && gps != null) return PhotoTagAnchor(gps, exact = false)
    return PhotoTagAnchor(mapCenter, exact = false)
}

fun photoTagDownloadBbox(anchor: LatLon, radiusMeters: Double = PHOTO_TAG_CANDIDATE_RADIUS_METERS) =
    anchor.enclosingBoundingBox(radiusMeters)

fun photoTagLocalSearchBbox(center: LatLon, radiusMeters: Double = PHOTO_TAG_LOCAL_SEARCH_RADIUS_METERS) =
    center.enclosingBoundingBox(radiusMeters)

fun nearestPhotoTagPlaceAt(
    elements: Iterable<Pair<Element, LatLon>>,
    click: LatLon,
    maxDistanceMeters: Double,
): ElementKey? = elements
    .filter { (el, _) -> el.isPlaceOrDisusedPlace() }
    .mapNotNull { (el, pos) ->
        val d = pos.distanceTo(click)
        if (d > maxDistanceMeters) null else el.key to d
    }
    .minByOrNull { it.second }
    ?.first

fun elementCenterGeometry(el: Element, pos: LatLon) = ElementPointGeometry(pos)
