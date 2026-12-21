package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.osm_opening_hours.parser.toOpeningHoursOrNull

internal val PHOTO_TAG_PRIMARY_KEYS = setOf(
    "shop", "amenity", "craft", "office", "leisure", "tourism", "club",
)

fun photoTagValuesEqual(key: String, a: String, b: String): Boolean {
    if (a == b) return true
    return when {
        PhotoTagProposalEngine.isOpeningHoursKey(key) ->
            openingHoursEqual(a, b)
        isPhoneKey(key) -> phoneDigitsEqual(a, b)
        isWebsiteKey(key) -> websiteEqual(a, b)
        else -> a.trim().equals(b.trim(), ignoreCase = true)
    }
}

private fun isPhoneKey(key: String): Boolean = key.lowercase() in setOf(
    "phone", "fax", "contact:phone", "contact:fax", "mobile", "contact:mobile",
)

private fun isWebsiteKey(key: String): Boolean = key.lowercase() in setOf(
    "website", "contact:website", "opening_hours:url", "url",
)

private fun phoneDigitsEqual(a: String, b: String): Boolean =
    normalizePhoneDigits(a) == normalizePhoneDigits(b)

/** Compare digits without country code and leading zeros. */
fun normalizePhoneDigits(value: String): String {
    val digits = value.filter { it.isDigit() }
    if (digits.length <= 10) return digits.trimStart('0')
    val tail = digits.takeLast(10).trimStart('0')
    val shorter = digits.takeLast(11).trimStart('0')
    return if (shorter.length >= 8) shorter else tail
}

private fun websiteEqual(a: String, b: String): Boolean {
    fun norm(v: String): String {
        var s = v.trim().lowercase()
        s = s.removePrefix("http://").removePrefix("https://")
        s = s.removePrefix("www.")
        s = s.trimEnd('/')
        return s
    }
    return norm(a) == norm(b)
}

private fun openingHoursEqual(a: String, b: String): Boolean {
    val pa = a.toOpeningHoursOrNull(lenient = true) ?: return false
    val pb = b.toOpeningHoursOrNull(lenient = true) ?: return false
    return pa == pb
}

fun photoTagNormalizeName(value: String): String =
    value.lowercase()
        .replace('ß', 's')
        .replace(Regex("""[^\p{L}\p{N}]+"""), "")
        .replace(Regex("""(gmbh|kg|ek|ev|ag|ohg|ug|inc|ltd|llc)$"""), "")

fun photoTagNamesDiffer(a: String?, b: String?): Boolean {
    if (a.isNullOrBlank() || b.isNullOrBlank()) return false
    val na = photoTagNormalizeName(a)
    val nb = photoTagNormalizeName(b)
    if (na == nb) return false
    if (na.contains(nb) || nb.contains(na)) return false
    return true
}