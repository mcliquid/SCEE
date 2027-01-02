package de.westnordost.streetcomplete.quests.charge

import de.westnordost.streetcomplete.osm.charge.OsmCharge
import de.westnordost.streetcomplete.osm.charge.parseOsmCharge
import de.westnordost.streetcomplete.osm.charge.toChargeAmountDouble
import de.westnordost.streetcomplete.osm.duration.DurationUnit

internal data class ChargeFormInitialState(
    val amount: Double?,
    val durationUnit: DurationUnit?,
    val showTimeUnit: Boolean,
    /** Existing charge tag is present but not in a form the editor can safely round-trip. */
    val existingChargeUnreadable: Boolean,
) {
    fun isComplete(amount: Double?, durationUnit: DurationUnit?): Boolean =
        !existingChargeUnreadable &&
            amount != null && amount != 0.0 && (!showTimeUnit || durationUnit != null)
}

/** Shared quest/overlay form initialization (unit-tested). */
internal fun chargeFormInitialState(chargeTag: String?): ChargeFormInitialState {
    val trimmedTag = chargeTag?.trim()?.takeIf { it.isNotEmpty() }
    val parsed = trimmedTag?.let(::parseOsmCharge)
    val existingChargeUnreadable = trimmedTag != null && parsed == null
    val showTimeUnit = when {
        existingChargeUnreadable -> false
        trimmedTag == null -> true
        parsed!!.unknownTimeUnit != null -> true
        parsed.timeUnit != null -> true
        else -> false
    }
    return ChargeFormInitialState(
        amount = parsed?.amount?.toChargeAmountDouble(),
        durationUnit = initialDurationUnit(trimmedTag, parsed, existingChargeUnreadable),
        showTimeUnit = showTimeUnit,
        existingChargeUnreadable = existingChargeUnreadable,
    )
}

private fun initialDurationUnit(
    chargeTag: String?,
    parsed: OsmCharge?,
    existingChargeUnreadable: Boolean,
): DurationUnit? = when {
    chargeTag == null -> DurationUnit.HOURS
    existingChargeUnreadable -> null
    parsed!!.unknownTimeUnit != null -> null
    else -> parsed.timeUnit
}