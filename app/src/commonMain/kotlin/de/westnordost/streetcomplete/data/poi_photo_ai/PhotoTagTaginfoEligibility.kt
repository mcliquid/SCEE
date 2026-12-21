package de.westnordost.streetcomplete.data.poi_photo_ai

private val TAGINFO_VALUE_REGEX = Regex("""[a-z0-9_]+(;[a-z0-9_]+)*""")
private val TAGINFO_KEY_REGEX = Regex("""[a-z0-9_]+(:[A-Za-z0-9_-]+)*""")

/** Roots allowed without a suffix; compound keys must be listed explicitly. */
internal val TAGINFO_ALLOWED_ROOT_KEYS = PHOTO_TAG_PRIMARY_KEYS + setOf(
    "cuisine", "diet", "wheelchair", "takeaway", "delivery", "drive_through",
    "indoor_seating", "outdoor_seating", "smoking", "microbrewery", "brewery",
    "organic", "fair_trade", "vending", "fuel", "healthcare", "industrial",
    "building", "dog", "toilets", "changing_table", "internet_access", "wifi",
    "air_conditioning", "reservation", "beauty", "hairdresser", "sport",
)

private val TAGINFO_ALLOWED_COMPOUND_KEYS = setOf(
    "payment:cash", "payment:credit_cards", "payment:debit_cards", "payment:contactless",
    "payment:app", "payment:visa", "payment:mastercard", "payment:maestro",
    "payment:girocard", "payment:american_express", "payment:paypal",
)

/** Conservative filter: only standardized, non-personal OSM key-value pairs may be sent to Taginfo. */
fun photoTagEligibleForTaginfo(key: String, value: String): Boolean {
    if (PhotoTagProposalEngine.isForbiddenKey(key)) return false
    if (PhotoTagProposalEngine.isOpeningHoursKey(key)) return false
    if (!TAGINFO_KEY_REGEX.matches(key) || !TAGINFO_VALUE_REGEX.matches(value)) return false
    val normalized = key.lowercase()
    return when {
        ':' in normalized -> normalized in TAGINFO_ALLOWED_COMPOUND_KEYS
        else -> normalized in TAGINFO_ALLOWED_ROOT_KEYS
    }
}