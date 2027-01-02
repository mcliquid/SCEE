package de.westnordost.streetcomplete.osm.charge

import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.osm.duration.DurationUnit
import de.westnordost.streetcomplete.quests.charge.Charge
import de.westnordost.streetcomplete.quests.charge.applyTo
import de.westnordost.streetcomplete.util.ktx.formatPadded
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OsmChargeTest {

    @Test fun `parse 60 EUR per year`() {
        val parsed = parseOsmCharge("60 EUR/year")!!
        assertEquals("60", parsed.amount)
        assertEquals("EUR", parsed.currencyCode)
        assertEquals(DurationUnit.YEARS, parsed.timeUnit)
        assertNull(parsed.unknownTimeUnit)
    }

    @Test fun `serialize year charge`() {
        assertEquals("60 EUR/year", OsmCharge("60", "EUR", DurationUnit.YEARS).toTagValue())
    }

    @Test fun `roundtrip year charge via Charge writer`() {
        val tags = StringMapChangesBuilder(mapOf())
        Charge("60", "EUR", DurationUnit.YEARS).applyTo(tags)
        assertEquals("60 EUR/year", tags["charge"])
        val parsed = parseOsmCharge(tags["charge"]!!)!!
        assertEquals(DurationUnit.YEARS, parsed.timeUnit)
        assertEquals("60", parsed.amount)
    }

    @Test fun `roundtrip all editor time units`() {
        val cases = listOf(
            Triple("1", DurationUnit.MINUTES, "minute"),
            Triple("2", DurationUnit.HOURS, "hour"),
            Triple("3", DurationUnit.DAYS, "day"),
            Triple("4", DurationUnit.MONTHS, "month"),
            Triple("60", DurationUnit.YEARS, "year"),
        )
        for ((amount, unit, osmUnit) in cases) {
            val tag = "$amount EUR/$osmUnit"
            val parsed = parseOsmCharge(tag)!!
            assertEquals(unit, parsed.timeUnit)
            val tags = StringMapChangesBuilder(mapOf())
            Charge(parsed.amount, parsed.currencyCode, parsed.timeUnit).applyTo(tags)
            assertEquals("$amount EUR/$osmUnit", tags["charge"])
        }
    }

    @Test fun `writer uses locale neutral dot decimals as in AddChargeForm`() {
        val tags = StringMapChangesBuilder(mapOf())
        Charge(1.5.formatPadded(2, true), "EUR", DurationUnit.HOURS).applyTo(tags)
        assertEquals("1.50 EUR/hour", tags["charge"])
    }

    @Test fun `parse and serialize other time units`() {
        assertEquals(DurationUnit.MINUTES, parseOsmCharge("1 EUR/minute")!!.timeUnit)
        assertEquals(DurationUnit.HOURS, parseOsmCharge("2 EUR/hour")!!.timeUnit)
        assertEquals(DurationUnit.DAYS, parseOsmCharge("3 EUR/day")!!.timeUnit)
        assertEquals(DurationUnit.MONTHS, parseOsmCharge("4 EUR/month")!!.timeUnit)
        assertEquals("1.50 EUR/hour", OsmCharge("1.50", "EUR", DurationUnit.HOURS).toTagValue())
    }

    @Test fun `charge without time reference`() {
        val parsed = parseOsmCharge("5 EUR")!!
        assertNull(parsed.timeUnit)
        assertNull(parsed.unknownTimeUnit)
        assertEquals("5 EUR", parsed.toTagValue())
        val tags = StringMapChangesBuilder(mapOf())
        Charge("5", "EUR", null).applyTo(tags)
        assertEquals("5 EUR", tags["charge"])
    }

    @Test fun `decimal amount and other currency`() {
        assertEquals("2.50", parseOsmCharge("2.50 USD/day")!!.amount)
        assertEquals("USD", parseOsmCharge("2.50 USD/day")!!.currencyCode)
        assertEquals("12,5", parseOsmCharge("12,5 EUR/year")!!.amount)
    }

    @Test fun `unknown time unit is not mapped to hour`() {
        val parsed = parseOsmCharge("60 EUR/fortnight")!!
        assertNull(parsed.timeUnit)
        assertEquals("fortnight", parsed.unknownTimeUnit)
    }

    @Test fun `DurationUnit from osm year values`() {
        assertEquals(DurationUnit.YEARS, DurationUnit.fromOsmValue("year"))
        assertEquals(DurationUnit.YEARS, DurationUnit.fromOsmValue("years"))
    }

    @Test fun `parse plural time units on existing tags`() {
        assertEquals(DurationUnit.HOURS, parseOsmCharge("2 EUR/hours")!!.timeUnit)
        assertEquals(DurationUnit.YEARS, parseOsmCharge("60 EUR/years")!!.timeUnit)
    }

    @Test fun `unsupported charge string is not parsed`() {
        assertNull(parseOsmCharge("€2/hour"))
        assertNull(parseOsmCharge("2 EUR/hour; deposit 50 EUR"))
    }
}