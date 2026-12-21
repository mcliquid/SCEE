package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.osm_opening_hours.parser.toOpeningHoursOrNull

/** Only join adjacent, disjoint weekdays with identical, non-overnight intervals.
 * Optional single-month prefixes must be present on every rule. No date ranges, fallback rules, holidays, comments or override selectors are rewritten. */
object OpeningHoursCompactor {
    private val rule = Regex("""(?:(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec): )?(Mo|Tu|We|Th|Fr|Sa|Su) ([01]\d|2[0-3]):[0-5]\d-([01]\d|2[0-3]):[0-5]\d""")

    fun compact(text: String): String? {
        data class Group(val month: String, val days: String, val hours: String)
        val groups = mutableListOf<Group>()
        val seen = mutableSetOf<String>()
        for (part in text.split(';')) {
            val value = part.trim()
            val match = rule.matchEntire(value) ?: return null
            val month = match.groupValues[1]
            val day = match.groupValues[2]
            val hours = value.takeLast(11)
            if (groups.isNotEmpty() && groups.first().month.isEmpty() != month.isEmpty()) return null
            if (!seen.add(month + day) || hours.take(5) >= hours.takeLast(5)) return null
            val previous = groups.lastOrNull()
            if (previous != null && previous.month == month && previous.hours == hours) {
                groups[groups.lastIndex] = previous.copy(days = previous.days + "," + day)
            } else groups += Group(month, day, hours)
        }
        if (groups.size == seen.size || text.toOpeningHoursOrNull() == null) return null
        return groups.joinToString("; ") { (month, days, hours) ->
            (if (month.isEmpty()) "" else "$month: ") + "$days $hours"
        }
            .takeIf { it.length < text.length && it.toOpeningHoursOrNull() != null }
    }

    fun fitOsmLength(value: String): String? =
        if (value.length < 255) value else compact(value)?.takeIf { it.length < 255 }
}
