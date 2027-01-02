package de.westnordost.streetcomplete.quests.charge

import de.westnordost.streetcomplete.osm.Tags
import de.westnordost.streetcomplete.osm.charge.OsmCharge
import de.westnordost.streetcomplete.osm.duration.DurationUnit
import de.westnordost.streetcomplete.osm.removeCheckDatesForKey
import de.westnordost.streetcomplete.osm.removeWithCheckDate
import de.westnordost.streetcomplete.osm.updateCheckDateForKey
import de.westnordost.streetcomplete.osm.updateWithCheckDate

sealed interface ChargeAnswer {
    data object NoCharge : ChargeAnswer
}

/**
 * Represents a simple charge for a specific time unit.
 *
 * @property amount the cost value, e.g. 1.50
 * @property currencyCode the currency code of the charge, e.g. "EUR"
 * @property timeUnit the unit of time the amount applies to (e.g. per hour, per day)
 */
data class Charge(
    val amount: String,
    val currencyCode: String,
    val timeUnit: DurationUnit? = null,
) : ChargeAnswer

fun ChargeAnswer.applyTo(tags: Tags) {
    when (this) {
        is Charge -> {
            val chargeValue = OsmCharge(amount, currencyCode, timeUnit).toTagValue()
            tags.updateWithCheckDate("charge", chargeValue)
            tags.updateCheckDateForKey("fee")
        }
        ChargeAnswer.NoCharge -> {
            tags.updateWithCheckDate("fee", "no")
            tags.remove("fee:conditional")
            tags.removeWithCheckDate("charge")
        }
    }
}
