package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.osm_opening_hours.parser.toOpeningHoursOrNull
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.ApplicationConstants.MAX_OSM_TAG_VALUE_LENGTH
import de.westnordost.streetcomplete.osm.opening_hours.hasCollidingWeekdays

data class PhotoTagProposalRow(
    val id: String,
    val key: String,
    val value: String,
    val evidence: String,
    val basis: String,
    val legibility: String,
    val note: String,
    val existingValue: String? = null,
    val selectedByDefault: Boolean = false,
    val enabled: Boolean = true,
    val presetWarning: Boolean = false,
    val evidenceWarning: Boolean = false,
    val blockReason: String? = null,
    /** Mutually exclusive alternatives share the same group id (the OSM key). */
    val conflictGroup: String? = null,
    val nsiDerived: Boolean = false,
)

data class PhotoTagProposalBundle(
    val rows: List<PhotoTagProposalRow>,
    val transcript: List<String>,
    val unreadable: List<String>,
    val conflicts: List<String>,
)

class PhotoTagProposalEngine(private val featureDictionary: FeatureDictionary) {

    fun buildProposals(
        response: PhotoTagResponse,
        poiIndex: Int,
        existingTags: Map<String, String>,
        transcript: List<String> = response.transcript,
        countryCode: String? = null,
    ): PhotoTagProposalBundle {
        val poi = response.pois.getOrNull(poiIndex)
            ?: return PhotoTagProposalBundle(
                emptyList(),
                response.transcript,
                response.unreadable,
                response.conflicts,
            )
        val transcriptText = transcript.joinToString("\n")
        val rawRows = mutableListOf<PhotoTagProposalRow>()
        var rowIndex = 0
        for (tag in poi.tags) {
            val mappedKey = mapContactKey(tag.key.trim(), existingTags) ?: continue
            if (isForbiddenKey(mappedKey)) continue
            if (response.conflicts.any { it.equals(mappedKey, ignoreCase = true) }) continue
            val value = tag.value.trim()
            val validation = validateTag(mappedKey, value)
            val existing = existingTags[mappedKey]
            if (mappedKey !in PHOTO_TAG_PRIMARY_KEYS && existing != null && photoTagValuesEqual(mappedKey, existing, validation.value)) continue
            if (mappedKey == "brand" && existingTags["nobrand"]?.equals("yes", ignoreCase = true) == true) continue
            if (mappedKey == "nobrand" && existingTags.containsKey("brand")) continue
            val evidenceWarning = hasEvidenceMismatch(mappedKey, validation.value, tag.evidence, transcriptText)
            val presetWarning = !mainTagMatchesPreset(mapOf(mappedKey to validation.value), mappedKey)
            val selected = validation.enabled &&
                !evidenceWarning &&
                !presetWarning &&
                validation.blockReason == null &&
                existing == null &&
                tag.basis == "observed" &&
                tag.legibility == "clear"
            rawRows += PhotoTagProposalRow(
                id = "r${rowIndex++}",
                key = mappedKey,
                value = validation.value,
                evidence = tag.evidence,
                basis = tag.basis,
                legibility = tag.legibility,
                note = tag.note,
                existingValue = existing?.takeIf { it != validation.value },
                selectedByDefault = selected,
                enabled = validation.enabled,
                presetWarning = presetWarning,
                evidenceWarning = evidenceWarning,
                blockReason = validation.blockReason,
            )
        }
        val withNsi = appendNsiDerivedRows(rawRows, existingTags, countryCode)
        return PhotoTagProposalBundle(
            finalizeRows(withNsi),
            response.transcript,
            response.unreadable,
            response.conflicts,
        )
    }

    fun mergeAccepted(rows: List<PhotoTagProposalRow>, acceptedIds: Set<String>): Map<String, String> =
        rows.filter { it.id in acceptedIds && it.enabled && it.blockReason == null }
            .groupBy { it.key }
            .mapNotNull { (key, selected) -> selected.singleOrNull()?.let { key to it.value } }
            .toMap()

    private fun finalizeRows(rows: List<PhotoTagProposalRow>): List<PhotoTagProposalRow> {
        val distinct = rows.distinctBy { it.key to it.value }
        return distinct.groupBy { it.key }.values.flatMap { group ->
            if (group.size == 1) group
            else group.map { it.copy(conflictGroup = it.key, selectedByDefault = false) }
        }
    }

    private data class Validation(val value: String, val enabled: Boolean, val blockReason: String?)

    private fun validateTag(key: String, rawValue: String): Validation {
        if (!key.fitsEditTagsFormLength()) {
            return Validation(rawValue, enabled = false, blockReason = "key_too_long")
        }
        if (!KEY_REGEX.matches(key)) {
            return Validation(rawValue, enabled = false, blockReason = "invalid_key")
        }
        var value = rawValue
        if (value.isEmpty()) return Validation(value, enabled = false, blockReason = "empty_value")
        if (!value.fitsEditTagsFormLength()) {
            if (isOpeningHoursKey(key)) {
                val compact = OpeningHoursCompactor.fitOsmLength(value)
                if (compact != null && compact.fitsEditTagsFormLength()) value = compact
                else return Validation(value, enabled = false, blockReason = "opening_hours_too_long")
            } else {
                return Validation(value, enabled = false, blockReason = "too_long")
            }
        }
        if (isOpeningHoursKey(key)) {
            val parsed = value.toOpeningHoursOrNull(lenient = true)
            if (parsed == null) {
                return Validation(value, enabled = false, blockReason = "opening_hours_syntax")
            }
            if (value.count { it == '"' } % 2 != 0) {
                return Validation(value, enabled = false, blockReason = "opening_hours_quotes")
            }
            // The editor collision check only supports a subset of valid OSM selectors.
            val collision = try {
                parsed.rules.hasCollidingWeekdays()
            } catch (_: IllegalArgumentException) {
                false
            }
            if (collision) return Validation(value, enabled = false, blockReason = "opening_hours_collision")
            val compacted = OpeningHoursCompactor.compact(value)
            if (compacted != null && compacted.length < value.length && compacted.toOpeningHoursOrNull(lenient = true) != null) {
                value = compacted
            }
        } else if (key in MAIN_TAGS && !OSM_VALUE_REGEX.matches(value)) {
            return Validation(value, enabled = false, blockReason = "invalid_value")
        } else when (contactKind(key)) {
            ContactKind.Phone -> if (!looksLikePhone(value)) {
                return Validation(value, enabled = false, blockReason = "phone")
            }
            ContactKind.Email -> if (!looksLikeEmail(value)) {
                return Validation(value, enabled = false, blockReason = "email")
            }
            ContactKind.Website -> if (!runCatching {
                val url = java.net.URI(value)
                url.scheme?.lowercase() in setOf("http", "https") && !url.host.isNullOrBlank() &&
                    url.userInfo == null && (url.port == -1 || url.port in 1..65535)
            }.getOrDefault(false)) {
                return Validation(value, enabled = false, blockReason = "website")
            }
            ContactKind.Other -> {}
        }
        return Validation(value, enabled = true, blockReason = null)
    }

    private fun appendNsiDerivedRows(
        rows: List<PhotoTagProposalRow>,
        existingTags: Map<String, String>,
        countryCode: String?,
    ): List<PhotoTagProposalRow> {
        val result = rows.toMutableList()
        var rowIndex = result.size
        val proposed = rows.associate { it.key to it.value }
        val merged = existingTags + proposed
        val nameRow = result.firstOrNull { it.key == "name" } ?: return result
        val preset = findUnambiguousBrandPreset(merged, nameRow.value, countryCode) ?: return result
        val canonicalName = preset.addTags["name"] ?: return result
        val nameIdx = result.indexOfFirst { it.key == "name" }
        if (nameIdx >= 0 && !canonicalName.equals(result[nameIdx].value, ignoreCase = true)) {
            val old = result[nameIdx]
            result[nameIdx] = old.copy(value = canonicalName)
        }
        for ((key, value) in preset.addTags) {
            if (key == "name" || key in existingTags || result.any { it.key == key }) continue
            if (isForbiddenKey(key)) continue
            val validation = validateTag(key, value)
            if (!validation.enabled || validation.blockReason != null) continue
            result += PhotoTagProposalRow(
                id = "nsi${rowIndex++}",
                key = key,
                value = validation.value,
                evidence = "",
                basis = "nsi",
                legibility = "clear",
                note = "",
                existingValue = existingTags[key],
                selectedByDefault = false,
                enabled = true,
                nsiDerived = true,
            )
        }
        return result
    }

    private fun findUnambiguousBrandPreset(
        tags: Map<String, String>,
        aiName: String,
        countryCode: String?,
    ): de.westnordost.osmfeatures.Feature? {
        val main = MAIN_TAGS.firstOrNull { tags.containsKey(it) } ?: return null
        val candidates = featureDictionary.byTags(mapOf(main to tags[main]!!))
            .isSuggestion(true)
            .find()
            .filter { feature ->
                val presetName = feature.addTags["name"] ?: return@filter false
                presetName.equals(aiName, ignoreCase = true) ||
                    aiName.contains(presetName, ignoreCase = true) ||
                    presetName.contains(aiName, ignoreCase = true)
            }
            .filter { feature ->
                countryCode == null || feature.includeCountryCodes.isEmpty() ||
                    feature.includeCountryCodes.any { it.equals(countryCode, ignoreCase = true) }
            }
            .toList()
        return candidates.singleOrNull()
    }

    private fun mainTagMatchesPreset(tags: Map<String, String>, changedKey: String): Boolean {
        if (changedKey !in MAIN_TAGS) return true
        return featureDictionary.byTags(tags).isSuggestion(false).find().any()
    }

    companion object {
        /** Same rule as [de.westnordost.streetcomplete.screens.main.bottom_sheet.EditTagsForm] save validation. */
        internal fun String.fitsEditTagsFormLength(): Boolean = length < MAX_OSM_TAG_VALUE_LENGTH

        private val KEY_REGEX = Regex("""[a-z0-9_]+(:[A-Za-z0-9_-]+)*""")
        private val OSM_VALUE_REGEX = Regex("""[a-z0-9_]+(;[a-z0-9_]+)*""")
        private         val MAIN_TAGS = PHOTO_TAG_PRIMARY_KEYS + setOf("healthcare", "industrial")
        val MAIN_TAGS_FOR_HINTS: Set<String> = PHOTO_TAG_PRIMARY_KEYS
        private val FORBIDDEN = setOf("source", "note", "fixme")
        private val COORD_KEYS = setOf("lat", "lon", "location", "coord", "coordinates")

        fun isForbiddenKey(key: String): Boolean =
            key in FORBIDDEN || COORD_KEYS.any { key == it || key.startsWith("$it:") }

        fun isOpeningHoursKey(key: String): Boolean =
            key == "opening_hours" || (key.startsWith("opening_hours:") && key != "opening_hours:url")

        private enum class ContactKind { Phone, Email, Website, Other }

        private fun contactKind(key: String): ContactKind = when (key.lowercase()) {
            "phone", "fax", "contact:phone", "contact:fax", "mobile", "contact:mobile" -> ContactKind.Phone
            "email", "contact:email" -> ContactKind.Email
            "website", "contact:website", "opening_hours:url", "url" -> ContactKind.Website
            else -> ContactKind.Other
        }

        private fun looksLikePhone(value: String): Boolean {
            val stripped = value.replace(Regex("(?i)ext\\."), "")
            if (Regex("[A-Za-z@*…?]").containsMatchIn(stripped)) return false
            return stripped.count { it.isDigit() } >= 5
        }

        private fun looksLikeEmail(value: String): Boolean =
            value.split(";").all { part -> EMAIL_REGEX.matches(part.trim()) }

        private val EMAIL_REGEX = Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""")

        fun hasEvidenceMismatch(key: String, value: String, evidence: String, transcript: String): Boolean {
            val quote = evidence.ifBlank { transcript }
            val haystack = quote.lowercase()
            if (key.startsWith("addr:")) {
                val tokens = value.split(Regex("""[\s,/\-]+""")).filter { it.length >= 2 }
                if (tokens.any { !haystack.contains(it.lowercase()) }) return true
            }
            if (isOpeningHoursKey(key)) {
                return openingHoursEvidenceMismatch(value, quote)
            }
            if (contactKind(key) == ContactKind.Phone) {
                val normalized = normalizePhoneDigits(value)
                if (normalized.length >= 5) {
                    val evidenceDigits = normalizePhoneDigits(quote)
                    if (!evidenceDigits.contains(normalized) && !normalized.contains(evidenceDigits)) return true
                }
                return false
            }
            val digits = value.filter { it.isDigit() }
            if (digits.length >= 4) {
                val evidenceDigits = quote.filter { it.isDigit() }
                if (!evidenceDigits.contains(digits)) return true
            }
            return false
        }

        private fun openingHoursEvidenceMismatch(value: String, quote: String): Boolean {
            val numbers = Regex("""\d+""").findAll(value).map { it.value.toIntOrNull() }.filterNotNull().toList()
            for (n in numbers) {
                if (n == 0) continue
                if (n !in 0..24 && n % 60 == 0) {
                    if (!quote.contains(n.toString())) return true
                } else if (!quote.contains(n.toString())) return true
            }
            return false
        }

        private fun mapContactKey(rawKey: String, existingTags: Map<String, String>): String? {
            val key = rawKey.lowercase()
            val plain = if (key == "url") "website" else key.removePrefix("contact:")
            if (plain in setOf("instagram", "facebook", "whatsapp")) return "contact:$plain"
            if (plain !in setOf("phone", "mobile", "email", "website", "fax")) return key
            val prefixed = "contact:$plain"
            return when {
                plain in existingTags -> plain
                prefixed in existingTags -> prefixed
                existingTags.keys.any { it.startsWith("contact:") } -> prefixed
                else -> plain
            }
        }
    }
}
