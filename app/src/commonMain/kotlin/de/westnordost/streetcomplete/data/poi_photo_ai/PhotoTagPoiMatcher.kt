package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.ElementKey
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.osm.places.isPlaceOrDisusedPlace
import de.westnordost.streetcomplete.util.math.distanceTo

const val PHOTO_TAG_LOCAL_SEARCH_RADIUS_METERS = 500.0
const val PHOTO_TAG_CANDIDATE_RADIUS_METERS = 150.0
const val PHOTO_TAG_GPS_ONLY_RADIUS_METERS = 100.0
const val PHOTO_TAG_EXACT_ANCHOR_NEAR_METERS = 75.0
const val PHOTO_TAG_OCCUPIED_PIN_METERS = 8.0

data class PhotoTagMatchHints(
    val name: String? = null,
    val brand: String? = null,
    val mainTagKey: String? = null,
    val mainTagValue: String? = null,
    val addrStreet: String? = null,
    val addrHousenumber: String? = null,
    val addrPostcode: String? = null,
    val addrCity: String? = null,
)

enum class PhotoTagCandidateTier { Exact, Similar, SameAddress }

data class PhotoTagPlaceCandidate(
    val key: ElementKey,
    val label: String,
    val tags: Map<String, String>,
    val position: LatLon,
    val tier: PhotoTagCandidateTier,
    val distanceToAnchorMeters: Double,
) {
    val isVacant: Boolean get() = tags["shop"] == "vacant" || tags.containsKey("disused:shop")
}

fun photoTagMatchHintsFromTags(tags: Map<String, String>): PhotoTagMatchHints {
    val mainKey = PHOTO_TAG_PRIMARY_KEYS.firstOrNull { tags.containsKey(it) }
    return PhotoTagMatchHints(
        name = tags["name"]?.takeIf { it.isNotBlank() },
        brand = tags["brand"]?.takeIf { it.isNotBlank() },
        mainTagKey = mainKey,
        mainTagValue = mainKey?.let { tags[it] },
        addrStreet = tags["addr:street"]?.takeIf { it.isNotBlank() },
        addrHousenumber = tags["addr:housenumber"]?.takeIf { it.isNotBlank() },
        addrPostcode = tags["addr:postcode"]?.takeIf { it.isNotBlank() },
        addrCity = tags["addr:city"]?.takeIf { it.isNotBlank() },
    )
}

/** Tiered candidates near [anchor]. [gpsOnlyAnchor] widens distance for name-only matches (100 m). */
fun matchPhotoTagPlaceCandidates(
    elements: Iterable<Pair<Element, LatLon>>,
    anchor: LatLon,
    hints: PhotoTagMatchHints,
    radiusMeters: Double = PHOTO_TAG_CANDIDATE_RADIUS_METERS,
    gpsOnlyAnchor: Boolean = false,
): List<PhotoTagPlaceCandidate> = elements
    .filter { (el, _) -> el.isPlaceOrDisusedPlace() }
    .mapNotNull { (el, pos) ->
        val d = pos.distanceTo(anchor)
        if (d > radiusMeters) return@mapNotNull null
        val tier = classifyPhotoTagCandidate(el.tags, hints, d, gpsOnlyAnchor) ?: return@mapNotNull null
        PhotoTagPlaceCandidate(
            key = el.key,
            label = photoTagPoiLabel(el.tags),
            tags = el.tags,
            position = pos,
            tier = tier,
            distanceToAnchorMeters = d,
        )
    }
    .sortedWith(compareBy({ it.tier }, { it.distanceToAnchorMeters }))

/** Automatic target: unique tier-1 non-vacant candidate near the resolved anchor. */
fun pickAutomaticPhotoTagTarget(
    candidates: List<PhotoTagPlaceCandidate>,
    anchor: LatLon = candidates.firstOrNull()?.position ?: LatLon(0.0, 0.0),
    hints: PhotoTagMatchHints = PhotoTagMatchHints(),
): PhotoTagPlaceCandidate? {
    val tier1 = candidates.filter { c ->
        c.tier == PhotoTagCandidateTier.Exact && !c.isVacant &&
            photoTagCandidateConsistentWithAnchor(c, anchor, hints)
    }
    return tier1.singleOrNull()
}

private fun classifyPhotoTagCandidate(
    tags: Map<String, String>,
    hints: PhotoTagMatchHints,
    distanceMeters: Double,
    gpsOnlyAnchor: Boolean,
): PhotoTagCandidateTier? {
    val nameOk = hints.name != null && photoTagNameMatches(tags["name"], hints.name)
    val brandOk = hints.brand != null && photoTagNameMatches(tags["brand"] ?: tags["name"], hints.brand)
    val addrOk = photoTagAddressMatches(tags, hints)
    val nearEnough = distanceMeters <= if (gpsOnlyAnchor) PHOTO_TAG_GPS_ONLY_RADIUS_METERS
    else PHOTO_TAG_EXACT_ANCHOR_NEAR_METERS
    val hasObjectAddr = tags["addr:street"] != null || tags["addr:housenumber"] != null

    if (nameOk && (addrOk || (!hasObjectAddr && nearEnough))) {
        return PhotoTagCandidateTier.Exact
    }
    if (nameOk || brandOk) return PhotoTagCandidateTier.Similar
    if (addrOk) return PhotoTagCandidateTier.SameAddress
    return null
}

fun photoTagNameMatches(existing: String?, hint: String): Boolean {
    if (existing == null) return false
    val a = photoTagNormalizeName(existing)
    val b = photoTagNormalizeName(hint)
    if (a == b) return true
    return a.contains(b) || b.contains(a)
}

fun photoTagAddressMatches(tags: Map<String, String>, hints: PhotoTagMatchHints): Boolean {
    if (hints.addrStreet == null && hints.addrHousenumber == null) return false
    val street = tags["addr:street"]
    val hn = tags["addr:housenumber"]
    if (hints.addrStreet != null && !photoTagStreetEqual(street, hints.addrStreet)) return false
    if (hints.addrHousenumber != null && !photoTagHousenumberEqual(hn, hints.addrHousenumber)) return false
  return hints.addrStreet != null || hints.addrHousenumber != null
}

fun photoTagStreetEqual(a: String?, b: String?): Boolean {
    if (a == null || b == null) return false
    fun norm(s: String) = photoTagNormalizeName(s)
        .replace("strasse", "str")
        .replace("straße", "str")
    return norm(a) == norm(b)
}

fun photoTagHousenumberEqual(a: String?, b: String?): Boolean {
    if (a == null || b == null) return false
    val left = a.lowercase().replace(" ", "").split(';', ',')
    val right = b.lowercase().replace(" ", "").split(';', ',')
    return left.any { x -> right.any { y ->
        if (x == y && x.isNotEmpty() && '-' !in x) true
        else {
            val first = houseNumberRange(x)
            val second = houseNumberRange(y)
            first != null && second != null && first.first <= second.last && second.first <= first.last
        }
    } }
}

private fun houseNumberRange(value: String): IntRange? {
    val start = value.substringBefore('-').toIntOrNull() ?: return null
    val end = value.substringAfter('-').toIntOrNull() ?: return null
    return if (start >= 0 && end >= start) start..end else null
}

fun photoTagPoiLabel(tags: Map<String, String>): String {
    val name = tags["name"] ?: tags["brand"] ?: tags["operator"]
    val street = listOfNotNull(tags["addr:street"], tags["addr:housenumber"]).joinToString(" ")
    return listOfNotNull(name, street.takeIf { it.isNotBlank() }).joinToString(" · ")
        .ifBlank {
            tags.filterKeys { it in PHOTO_TAG_PRIMARY_KEYS }.entries.firstOrNull()
                ?.let { "${it.key}=${it.value}" } ?: "POI"
        }
}

@Deprecated("Use tiered matchPhotoTagPlaceCandidates", ReplaceWith("matchPhotoTagPlaceCandidates"))
fun matchNearbyPhotoTagPois(
    elements: Iterable<Pair<Element, LatLon>>,
    gps: LatLon?,
    crosshair: LatLon,
    hints: PhotoTagMatchHints,
    radiusMeters: Double = PHOTO_TAG_GPS_ONLY_RADIUS_METERS,
): List<PhotoTagPoiMatchCandidate> = matchPhotoTagPlaceCandidates(
    elements, crosshair, hints, radiusMeters, gpsOnlyAnchor = gps != null,
).map {
    PhotoTagPoiMatchCandidate(
        key = it.key,
        label = it.label,
        score = when (it.tier) {
            PhotoTagCandidateTier.Exact -> 3.0
            PhotoTagCandidateTier.Similar -> 2.0
            PhotoTagCandidateTier.SameAddress -> 1.0
        },
        distanceToGpsMeters = gps?.let { g -> it.position.distanceTo(g) },
        distanceToCrosshairMeters = it.distanceToAnchorMeters,
    )
}

data class PhotoTagPoiMatchCandidate(
    val key: ElementKey,
    val label: String,
    val score: Double,
    val distanceToGpsMeters: Double?,
    val distanceToCrosshairMeters: Double,
)