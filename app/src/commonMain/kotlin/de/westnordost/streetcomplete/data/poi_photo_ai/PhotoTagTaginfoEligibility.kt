package de.westnordost.streetcomplete.data.poi_photo_ai

private val TAGINFO_VALUE_REGEX = Regex("""[a-z0-9_]+(;[a-z0-9_]+)*""")
private val TAGINFO_KEY_REGEX = Regex("""[a-z0-9_]+(:[A-Za-z0-9_-]+)*""")

private val TAGINFO_EXCLUDED_KEYS = setOf(
    "name", "brand", "operator", "ref", "email", "phone", "fax", "mobile", "website", "url",
    "description", "inscription", "note", "fixme", "source", "image", "addr:housenumber",
    "addr:street", "addr:city", "addr:postcode", "addr:country", "addr:full", "addr:place",
    "opening_hours", "height", "width", "length", "capacity", "population",
)
private val TAGINFO_EXCLUDED_PREFIXES = listOf("addr:", "contact:")

/** Conservative filter: only standardized, non-personal OSM key-value pairs may be sent to Taginfo. */
fun photoTagEligibleForTaginfo(key: String, value: String): Boolean {
    if (PhotoTagProposalEngine.isForbiddenKey(key)) return false
    if (PhotoTagProposalEngine.isOpeningHoursKey(key)) return false
    if (key.lowercase() in TAGINFO_EXCLUDED_KEYS) return false
    if (TAGINFO_EXCLUDED_PREFIXES.any { key.startsWith(it, ignoreCase = true) }) return false
    if (!TAGINFO_KEY_REGEX.matches(key) || !TAGINFO_VALUE_REGEX.matches(value)) return false
    return true
}