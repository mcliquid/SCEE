package de.westnordost.streetcomplete.osm.charge

import de.westnordost.streetcomplete.osm.duration.DurationUnit

/** Parsed value of an OSM `charge` tag (amount, ISO 4217 currency, optional time unit). */
data class OsmCharge(
    val amount: String,
    val currencyCode: String,
    val timeUnit: DurationUnit? = null,
    /** Present when the tag had `/…` but the unit is not supported in the editor. */
    val unknownTimeUnit: String? = null,
) {
    fun toTagValue(): String = buildString {
        append(amount)
        append(' ')
        append(currencyCode)
        if (timeUnit != null) {
            append('/')
            append(timeUnit.toOsmValue(usePlural = false))
        }
    }
}

private val CHARGE_TAG_REGEX = Regex(
    """^\s*(?<amount>[\d.,]+)\s+(?<currency>[A-Za-z]{3})(?:/(?<unit>[^\s]+))?\s*$"""
)

/** @return null if amount or currency cannot be read. */
fun parseOsmCharge(value: String): OsmCharge? {
    val match = CHARGE_TAG_REGEX.matchEntire(value.trim()) ?: return null
    val amount = match.groups["amount"]!!.value
    val currency = match.groups["currency"]!!.value.uppercase()
    val unitRaw = match.groups["unit"]?.value
    if (unitRaw == null) {
        return OsmCharge(amount, currency)
    }
    val unit = DurationUnit.fromOsmValue(unitRaw)
    return if (unit != null) {
        OsmCharge(amount, currency, timeUnit = unit)
    } else {
        OsmCharge(amount, currency, unknownTimeUnit = unitRaw)
    }
}

/** Locale-neutral parse for numeric input fields (accepts `.` and `,` as decimal separator). */
fun String.toChargeAmountDouble(): Double? {
    val normalized = trim().replace(',', '.')
    return normalized.toDoubleOrNull()
}