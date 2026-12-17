package de.westnordost.streetcomplete.osm.traffic_sign

import java.net.URLEncoder

/** The page of the OSM Traffic Sign Tool for exactly these signs, e.g.
 *  https://trafficsigns.osm-verkehrswende.org/DE?signs=DE%3A260%2C1026-36%2C1022-11
 *  Only a link to look the signs up: nothing the tool says is taken over.
 *
 *  null if there is nothing the tool can show: no signs, "none", named values like city_limit
 *  (not signs of a catalogue) or a value that can not be read (other or several countries). The
 *  tool knows no directions, so each direction of a way gets its own link. */
fun trafficSignToolUrl(value: TrafficSignValue): String? {
    if (value.isUnparseable || value.isNone || value.parts.isEmpty()) return null
    val country = value.country ?: return null
    if (value.parts.any { it.isNamedValue }) return null
    // the whole value, in the order it is tagged; '+' would be read as a plus sign, not a space
    val signs = URLEncoder.encode(value.toOsmValue(), "UTF-8").replace("+", "%20")
    return "$TRAFFIC_SIGN_TOOL_URL/$country?signs=$signs"
}

private const val TRAFFIC_SIGN_TOOL_URL = "https://trafficsigns.osm-verkehrswende.org"
