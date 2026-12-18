package de.westnordost.streetcomplete.data.search

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon

sealed interface Wgs84CoordinateParseResult {
    data object NotACoordinateQuery : Wgs84CoordinateParseResult
    data class Valid(val position: LatLon) : Wgs84CoordinateParseResult
    data object Invalid : Wgs84CoordinateParseResult
}

private val DECIMAL_DEGREES_PAIR = Regex(
    """^\s*([+-]?(?:\d+(?:\.\d*)?|\.\d+))\s*,\s*([+-]?(?:\d+(?:\.\d*)?|\.\d+))\s*$"""
)

/** Lat, lon decimal degrees (WGS84); entire query must match — no Photon for recognized pairs. */
fun parseWgs84DecimalDegreesPair(text: String): Wgs84CoordinateParseResult {
    val match = DECIMAL_DEGREES_PAIR.matchEntire(text) ?: return Wgs84CoordinateParseResult.NotACoordinateQuery
    val lat = match.groupValues[1].toDoubleOrNull() ?: return Wgs84CoordinateParseResult.Invalid
    val lon = match.groupValues[2].toDoubleOrNull() ?: return Wgs84CoordinateParseResult.Invalid
    if (!lat.isFinite() || !lon.isFinite()) return Wgs84CoordinateParseResult.Invalid
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return Wgs84CoordinateParseResult.Invalid
    return Wgs84CoordinateParseResult.Valid(LatLon(lat, lon))
}

fun wgs84CoordinatePlace(label: String, position: LatLon): PhotonPlace =
    PhotonPlace(label.trim(), "", position, PlaceType.Place)